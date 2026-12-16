package com.tortoise.ratelimit;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * Sends real HTTP requests to a running Tomcat. Forwarded headers are handled by the servlet
 * container (Tomcat's RemoteIpValve), which MockMvc skips, so these tests need a real server.
 */
abstract class RealHttpLogins {

    static final String BAD_LOGIN = "{\"email\":\"nobody@example.com\",\"password\":\"guess-guess\"}";

    private final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort
    int port;

    @Autowired
    RateLimiter rateLimiter;

    @Autowired
    RateLimitProperties limits;

    @BeforeEach
    void forgetBuckets() {
        rateLimiter.reset();
    }

    /** A failed login sent with the given X-Forwarded-For header; returns the status code. */
    int badLoginWithForwardedFor(String forwardedFor) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/auth/login"))
                .header("Content-Type", "application/json")
                .header("X-Forwarded-For", forwardedFor)
                .POST(HttpRequest.BodyPublishers.ofString(BAD_LOGIN))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}
