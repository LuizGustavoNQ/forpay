package com.forpay.gateway;

import java.io.IOException;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
class RateLimitInterceptor implements HandlerInterceptor {
    private static final DefaultRedisScript<Long> INCREMENT_WITH_EXPIRY = new DefaultRedisScript<>(
            "local count = redis.call('INCR', KEYS[1]); "
                    + "if count == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]); end; "
                    + "return count",
            Long.class);

    private final StringRedisTemplate redis;
    private final int requestLimit;
    private final int windowSeconds;

    RateLimitInterceptor(
            StringRedisTemplate redis,
            @Value("${forpay.rate-limit.requests}") int requestLimit,
            @Value("${forpay.rate-limit.window-seconds}") int windowSeconds) {
        this.redis = redis;
        this.requestLimit = requestLimit;
        this.windowSeconds = windowSeconds;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwtAuthentication)) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return false;
        }

        String subject = jwtAuthentication.getToken().getSubject();
        if (subject == null || subject.isBlank()) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return false;
        }
        String key = "forpay:rate-limit:" + subject;
        try {
            Long requestCount = redis.execute(INCREMENT_WITH_EXPIRY, List.of(key), Integer.toString(windowSeconds));
            if (requestCount == null) {
                response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                return false;
            }
            if (requestCount > requestLimit) {
                response.setStatus(429);
                response.setHeader("Retry-After", Integer.toString(windowSeconds));
                response.setContentType("application/problem+json");
                response.getWriter().write(
                        "{\"title\":\"Too Many Requests\",\"status\":429,\"detail\":\"Rate limit exceeded\"}");
                return false;
            }
            return true;
        } catch (DataAccessException exception) {
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return false;
        }
    }
}
