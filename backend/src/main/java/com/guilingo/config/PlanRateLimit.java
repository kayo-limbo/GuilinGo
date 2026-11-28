package com.guilingo.config;

import com.guilingo.common.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

import java.time.Duration;

final class PlanRateLimit implements HandlerInterceptor {
    private static final long WINDOW = Duration.ofMinutes(1).toNanos();
    private final int limit;
    private long windowStart = System.nanoTime();
    private int requests;

    PlanRateLimit(int limit) {
        this.limit = limit;
    }

    @Override
    public synchronized boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!"POST".equals(request.getMethod())) {
            return true;
        }
        long elapsed = System.nanoTime() - windowStart;
        if (elapsed >= WINDOW) {
            windowStart += elapsed;
            elapsed = 0;
            requests = 0;
        }
        if (requests >= limit) {
            long seconds = (WINDOW - elapsed + 999_999_999) / 1_000_000_000;
            response.setHeader("Retry-After", Long.toString(seconds));
            throw new ApiException(429, "RATE_LIMITED", "规划请求较多，请稍后再试", true, null);
        }
        requests++;
        return true;
    }
}
