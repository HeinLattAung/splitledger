package com.splitledger.common.idempotency;

/**
 * What is stored under an idempotency key.
 *
 * @param state       IN_PROGRESS while the first request runs, COMPLETED once its response is saved
 * @param fingerprint SHA-256 of method, path and canonical JSON body
 * @param token       random per attempt, so only the request that reserved the key can complete or release it
 * @param status      HTTP status of the saved response (COMPLETED only)
 * @param contentType content type of the saved response (COMPLETED only)
 * @param body        Base64 response body (COMPLETED only)
 */
record IdempotencyRecord(State state, String fingerprint, String token,
                         Integer status, String contentType, String body) {

    enum State { IN_PROGRESS, COMPLETED }

    static IdempotencyRecord inProgress(String fingerprint, String token) {
        return new IdempotencyRecord(State.IN_PROGRESS, fingerprint, token, null, null, null);
    }

    IdempotencyRecord completed(int status, String contentType, String body) {
        return new IdempotencyRecord(State.COMPLETED, fingerprint, token, status, contentType, body);
    }
}
