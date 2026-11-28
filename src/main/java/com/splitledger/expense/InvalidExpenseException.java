package com.splitledger.expense;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * An expense request that is well-formed JSON but breaks a business rule
 * (splits don't add up, payer isn't a member, ...).
 *
 * <p>Extends Spring's {@link ErrorResponseException}, which the existing
 * {@code GlobalExceptionHandler} (via {@code ResponseEntityExceptionHandler})
 * already renders as a 400 {@link ProblemDetail}, so no handler change is needed.
 */
public class InvalidExpenseException extends ErrorResponseException {

    public InvalidExpenseException(String detail) {
        super(HttpStatus.BAD_REQUEST, problem(detail), null);
    }

    private static ProblemDetail problem(String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
        problem.setTitle("Invalid expense");
        return problem;
    }

    public String getDetail() {
        return getBody().getDetail();
    }
}
