package com.splitledger.profile;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * The current password given to confirm a change was missing or wrong. A 400 with a field error, so
 * forms show it next to the password field, like any other validation message.
 */
public class WrongPasswordException extends ErrorResponseException {

    public WrongPasswordException(String message) {
        super(HttpStatus.BAD_REQUEST, problem(message), null);
    }

    private static ProblemDetail problem(String message) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Check your current password.");
        problem.setTitle("Validation failed");
        problem.setProperty("errors", Map.of("currentPassword", message));
        return problem;
    }
}
