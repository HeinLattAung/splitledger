package com.splitledger.security;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;

/**
 * Brings the real security setup into {@code @WebMvcTest} slices, so controller
 * tests run through the same JWT filter, rules and 401/403 handling as production.
 */
@TestConfiguration
@Import({SecurityConfig.class, JwtService.class, ProblemDetailSecurityHandler.class})
public class WebSecurityTestConfig {
}
