package com.splitledger.money;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** A transaction that breaks a rule the request annotations can't express. Rendered as a 400. */
public class InvalidTransactionException extends ErrorResponseException {

    public InvalidTransactionException(String detail) {
        super(HttpStatus.BAD_REQUEST, problem(detail), null);
    }

    private static ProblemDetail problem(String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
        problem.setTitle("Invalid transaction");
        return problem;
    }
}
