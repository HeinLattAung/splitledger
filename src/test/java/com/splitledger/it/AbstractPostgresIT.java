package com.splitledger.it;

import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.client.RestClient;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import tools.jackson.databind.JsonNode;

/**
 * Base for integration tests: the full application on a random port, connected to a real
 * PostgreSQL 17 in Docker, with Flyway applying the real migrations.
 *
 * <ul>
 *   <li>One container for the whole run (singleton pattern): it starts once, and every IT class
 *       shares it and the cached Spring context. Tests isolate themselves with fresh users and
 *       groups instead of wiping tables.</li>
 *   <li>{@code @ServiceConnection} points the datasource (and Flyway) at the container; nothing in
 *       {@code application.yml} changes.</li>
 *   <li>{@code disabledWithoutDocker}: without Docker these tests are skipped, not failed.</li>
 *   <li>The outbox poller is off, so events stay PENDING exactly as the transaction wrote them.</li>
 *   <li>{@code ddl-auto=validate}: the context only starts if every entity matches the migrated schema.</li>
 * </ul>
 * Tests deliberately do not use {@code @Transactional}: every request commits for real, which is
 * what rollback and persistence checks need.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "splitledger.outbox.poller.enabled=false",
                "spring.jpa.hibernate.ddl-auto=validate"
        })
@Testcontainers(disabledWithoutDocker = true)
public abstract class AbstractPostgresIT {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    static {
        // Started manually (not with @Container) so it outlives each test class and the cached
        // Spring context never points at a stopped container.
        if (DockerClientFactory.instance().isDockerAvailable()) {
            POSTGRES.start();
        }
    }

    @LocalServerPort
    private int port;

    @Autowired
    protected JdbcTemplate jdbc;

    private RestClient client;

    /** HTTP response with its status and JSON body (null when the body is empty). */
    protected record Response(int status, JsonNode body) {
    }

    protected RestClient client() {
        if (client == null) {
            client = RestClient.builder().baseUrl("http://localhost:" + port).build();
        }
        return client;
    }

    protected Response post(String path, String token, Object body) {
        return client().post().uri(path)
                .headers(h -> {
                    if (token != null) {
                        h.setBearerAuth(token);
                    }
                })
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .exchange((request, response) -> new Response(response.getStatusCode().value(),
                        response.bodyTo(JsonNode.class)));
    }

    protected Response put(String path, String token, Object body) {
        return client().put().uri(path)
                .headers(h -> h.setBearerAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .exchange((request, response) -> new Response(response.getStatusCode().value(),
                        response.bodyTo(JsonNode.class)));
    }

    protected Response delete(String path, String token) {
        return client().delete().uri(path)
                .headers(h -> h.setBearerAuth(token))
                .exchange((request, response) -> new Response(response.getStatusCode().value(),
                        response.bodyTo(JsonNode.class)));
    }

    protected Response get(String path, String token) {
        return client().get().uri(path)
                .headers(h -> h.setBearerAuth(token))
                .exchange((request, response) -> new Response(response.getStatusCode().value(),
                        response.bodyTo(JsonNode.class)));
    }

    /** A registered user with a unique email, so tests never collide in the shared database. */
    protected record TestUser(UUID id, String email, String token) {
    }

    protected TestUser register(String name) {
        String email = name + "-" + UUID.randomUUID() + "@example.com";
        Response response = post("/api/auth/register", null, Map.of(
                "email", email, "password", "s3cret-pass", "fullName", name, "defaultCurrency", "USD"));
        if (response.status() != 201) {
            throw new IllegalStateException("register failed: " + response);
        }
        return new TestUser(UUID.fromString(response.body().get("user").get("id").asString()), email,
                response.body().get("token").asString());
    }

    /** Creates a group owned by {@code owner} with the given members added. Returns its id. */
    protected UUID groupWith(TestUser owner, TestUser... members) {
        Response group = post("/api/groups", owner.token(), Map.of("name", "IT group"));
        UUID groupId = UUID.fromString(group.body().get("id").asString());
        for (TestUser member : members) {
            post("/api/groups/" + groupId + "/members", owner.token(), Map.of("email", member.email()));
        }
        return groupId;
    }

    protected long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }
}
