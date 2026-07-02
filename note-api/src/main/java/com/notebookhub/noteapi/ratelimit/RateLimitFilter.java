package com.notebookhub.noteapi.ratelimit;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.distributed.BucketProxy;
import io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

    private final LettuceBasedProxyManager<byte[]> proxyManager;
    private final RateLimitProperties properties;
    private final ObjectMapper objectMapper;
    private final BucketConfiguration bucketConfiguration;

    public RateLimitFilter(LettuceBasedProxyManager<byte[]> proxyManager,
                           RateLimitProperties properties,
                           ObjectMapper objectMapper) {
        this.proxyManager = proxyManager;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.bucketConfiguration = BucketConfiguration.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(properties.capacity())
                        .refillGreedy(properties.capacity(), properties.period())
                        .build())
                .build();
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !properties.enabled() || !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String clientKey = resolveClientKey(request);
        ConsumptionProbe probe;
        try {
            BucketProxy bucket = proxyManager.builder()
                    .build(("rl:" + clientKey).getBytes(StandardCharsets.UTF_8), () -> bucketConfiguration);
            probe = bucket.tryConsumeAndReturnRemaining(1);
        } catch (RuntimeException e) {
            // fail-open: rate limit 저장소 장애가 API 장애로 번지면 안 됨.
            // 단, fail-open 동안은 무제한 허용이므로 반드시 관측 가능해야 함 → warn 로그
            log.warn("rate limit check failed, allowing request. key={}", clientKey, e);
            chain.doFilter(request, response);
            return;
        }

        if (probe.isConsumed()) {
            response.setHeader("X-RateLimit-Remaining", String.valueOf(probe.getRemainingTokens()));
            chain.doFilter(request, response);
            return;
        }

        long retryAfterSeconds = Math.max(1, probe.getNanosToWaitForRefill() / 1_000_000_000L);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.TOO_MANY_REQUESTS,
                "Rate limit exceeded. Retry after " + retryAfterSeconds + " seconds.");
        problem.setTitle("Too many requests");

        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.getWriter().write(objectMapper.writeValueAsString(problem));
    }

    // 인증 도입 전이라 X-User-Id 헤더를 신뢰 — 위조 가능하므로 IP fallback은 보조일 뿐,
    // 실제 방어는 JWT 도입(W5 이후) 시 principal 기반으로 교체
    private String resolveClientKey(HttpServletRequest request) {
        String userId = request.getHeader("X-User-Id");
        return userId != null && !userId.isBlank() ? "user:" + userId : "ip:" + request.getRemoteAddr();
    }
}
