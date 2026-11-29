package com.splitledger.common.idempotency;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import com.splitledger.security.AuthenticatedUser;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Makes {@code POST /api/groups/{id}/expenses}, {@code POST /api/groups/{id}/settlements} and {@code POST /api/me/transactions}
 * safe to retry when the client sends an {@code Idempotency-Key} header.
 *
 * <ol>
 *   <li>New key: reserve it (IN_PROGRESS, short lock TTL), run the request, and if it succeeded
 *       (2xx) save status + body as COMPLETED for the long TTL. On failure the key is released,
 *       so the client can fix the request and retry with the same key.</li>
 *   <li>Same key, same payload, finished: replay the saved response without running anything,
 *       marked with {@code Idempotent-Replayed: true}.</li>
 *   <li>Same key, different payload (or different endpoint): 409.</li>
 *   <li>Same key while the first request is still running: 409 with {@code Retry-After}.</li>
 * </ol>
 * Keys are scoped per user, so one user can never replay another user's response.
 * Requests without the header are passed through untouched.
 *
 * <p>Runs after Spring Security (it needs the authenticated user) and is registered by
 * {@link IdempotencyConfig}, not component-scanned.
 */
public class IdempotencyFilter extends OncePerRequestFilter {

    public static final String HEADER = "Idempotency-Key";
    public static final String REPLAYED_HEADER = "Idempotent-Replayed";

    private static final Logger log = LoggerFactory.getLogger(IdempotencyFilter.class);
    private static final Pattern IDEMPOTENT_PATH = Pattern.compile("^/api/(groups/[^/]+/(expenses|settlements)|me/transactions)$");
    /** Visible ASCII, no spaces; long enough for UUIDs and most client-generated keys. */
    private static final Pattern VALID_KEY = Pattern.compile("^[\\x21-\\x7E]{1,255}$");
    private static final String KEY_PREFIX = "idempotency:";
    private static final int MAX_RESERVE_ATTEMPTS = 3;

    private final IdempotencyStore store;
    private final IdempotencyProperties properties;
    private final JsonMapper recordMapper = JsonMapper.builder().build();
    /** Sorted keys and exact decimals, so formatting differences don't change the fingerprint. */
    private final JsonMapper canonicalMapper = JsonMapper.builder()
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();

    public IdempotencyFilter(IdempotencyStore store, IdempotencyProperties properties) {
        this.store = store;
        this.properties = properties;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !HttpMethod.POST.matches(request.getMethod())
                || !IDEMPOTENT_PATH.matcher(request.getRequestURI()).matches()
                || request.getHeader(HEADER) == null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String idempotencyKey = request.getHeader(HEADER).trim();
        if (!VALID_KEY.matcher(idempotencyKey).matches()) {
            writeProblem(request, response, HttpStatus.BAD_REQUEST, "Invalid Idempotency-Key",
                    "Idempotency-Key must be 1-255 visible ASCII characters without spaces.", null);
            return;
        }
        UUID userId = currentUserId();
        if (userId == null) {
            // Not authenticated: Spring Security has already decided; nothing to protect.
            chain.doFilter(request, response);
            return;
        }

        byte[] body = request.getInputStream().readAllBytes();
        String fingerprint = fingerprint(request.getMethod(), request.getRequestURI(), body);
        String storeKey = KEY_PREFIX + userId + ":" + idempotencyKey;
        String reservation = write(IdempotencyRecord.inProgress(fingerprint, UUID.randomUUID().toString()));

        try {
            if (!reserveOrAnswer(storeKey, reservation, fingerprint, request, response)) {
                return; // answered from the store (replay or 409)
            }
        } catch (RuntimeException e) {
            log.error("Idempotency store unavailable for {}", request.getRequestURI(), e);
            writeProblem(request, response, HttpStatus.SERVICE_UNAVAILABLE, "Service Unavailable",
                    "Idempotent requests are temporarily unavailable. Retry later, or send the request "
                            + "without an Idempotency-Key.", "5");
            return;
        }

        ContentCachingResponseWrapper captured = new ContentCachingResponseWrapper(response);
        boolean saved = false;
        try {
            chain.doFilter(new CachedBodyRequest(request, body), captured);
            int status = captured.getStatus();
            if (status >= 200 && status < 300) {
                saved = saveResponse(storeKey, reservation, captured, status);
            }
        } finally {
            if (!saved) {
                releaseQuietly(storeKey, reservation);
            }
            captured.copyBodyToResponse();
        }
    }

    /**
     * Returns true if this request now owns the key and should run. Otherwise writes the
     * response (replay or 409) and returns false.
     */
    private boolean reserveOrAnswer(String storeKey, String reservation, String fingerprint,
                                    HttpServletRequest request, HttpServletResponse response) throws IOException {
        for (int attempt = 0; attempt < MAX_RESERVE_ATTEMPTS; attempt++) {
            if (store.reserve(storeKey, reservation, properties.lockTtl())) {
                return true;
            }
            Optional<String> existing = store.get(storeKey);
            if (existing.isEmpty()) {
                continue; // expired or released between our two calls; try to reserve again
            }
            IdempotencyRecord record = read(existing.get());
            if (!record.fingerprint().equals(fingerprint)) {
                writeProblem(request, response, HttpStatus.CONFLICT, "Idempotency-Key reused",
                        "This Idempotency-Key was already used with a different request. "
                                + "Use a new key for a new request.", null);
                return false;
            }
            if (record.state() == IdempotencyRecord.State.IN_PROGRESS) {
                writeProblem(request, response, HttpStatus.CONFLICT, "Request in progress",
                        "A request with this Idempotency-Key is still being processed. Retry shortly.", "1");
                return false;
            }
            replay(record, response);
            return false;
        }
        writeProblem(request, response, HttpStatus.CONFLICT, "Request in progress",
                "A request with this Idempotency-Key is still being processed. Retry shortly.", "1");
        return false;
    }

    private boolean saveResponse(String storeKey, String reservation, ContentCachingResponseWrapper captured,
                                 int status) {
        IdempotencyRecord reserved = read(reservation);
        String completed = write(reserved.completed(status, captured.getContentType(),
                Base64.getEncoder().encodeToString(captured.getContentAsByteArray())));
        try {
            if (!store.complete(storeKey, reservation, completed, properties.ttl())) {
                log.warn("Idempotency reservation for {} expired before the request finished; "
                        + "the response was not saved for replay", storeKey);
            }
            return true;
        } catch (RuntimeException e) {
            // The write itself succeeded; only replay is lost. Keep the reservation until its lock TTL
            // so an immediate retry gets "in progress" instead of creating a duplicate.
            log.error("Could not save idempotent response for {}", storeKey, e);
            return true;
        }
    }

    private void replay(IdempotencyRecord record, HttpServletResponse response) throws IOException {
        byte[] body = Base64.getDecoder().decode(record.body());
        response.setStatus(record.status());
        if (record.contentType() != null) {
            response.setContentType(record.contentType());
        }
        response.setHeader(REPLAYED_HEADER, "true");
        response.setContentLength(body.length);
        response.getOutputStream().write(body);
    }

    private void releaseQuietly(String storeKey, String reservation) {
        try {
            store.release(storeKey, reservation);
        } catch (RuntimeException e) {
            log.warn("Could not release idempotency key {}; it expires on its own", storeKey, e);
        }
    }

    /** SHA-256 of method, path and the body as canonical JSON (falls back to raw bytes if not JSON). */
    String fingerprint(String method, String path, byte[] body) {
        byte[] canonical;
        try {
            canonical = body.length == 0 ? body : canonicalMapper.writeValueAsBytes(
                    canonicalMapper.readValue(body, Object.class));
        } catch (JacksonException e) {
            canonical = body;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update((method + "\n" + path + "\n").getBytes(StandardCharsets.UTF_8));
            digest.update(canonical);
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }

    private static UUID currentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser user) {
            return user.id();
        }
        return null;
    }

    private String write(IdempotencyRecord record) {
        return recordMapper.writeValueAsString(record);
    }

    private IdempotencyRecord read(String json) {
        return recordMapper.readValue(json, IdempotencyRecord.class);
    }

    private void writeProblem(HttpServletRequest request, HttpServletResponse response, HttpStatus status,
                              String title, String detail, String retryAfterSeconds) throws IOException {
        Map<String, Object> problem = new LinkedHashMap<>();
        problem.put("type", "about:blank");
        problem.put("title", title);
        problem.put("status", status.value());
        problem.put("detail", detail);
        problem.put("instance", request.getRequestURI());
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        if (retryAfterSeconds != null) {
            response.setHeader(HttpHeaders.RETRY_AFTER, retryAfterSeconds);
        }
        recordMapper.writeValue(response.getOutputStream(), problem);
    }
}
