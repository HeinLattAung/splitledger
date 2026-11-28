package com.splitledger.settlement;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * A settlement request that breaks a business rule (same payer and payee, non-member, ...).
 * Rendered as a 400 {@link ProblemDetail} by the existing {@code GlobalExceptionHandler}.
 */
public class InvalidSettlementException extends ErrorResponseException {

    public InvalidSettlementException(String detail) {
        super(HttpStatus.BAD_REQUEST, problem(detail), null);
    }

    private static ProblemDetail problem(String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
        problem.setTitle("Invalid settlement");
        return problem;
    }

    public String getDetail() {
        return getBody().getDetail();
    }
}
