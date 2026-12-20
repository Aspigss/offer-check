package cn.offercheck;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import java.io.IOException;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
class WebConfig implements WebMvcConfigurer {
    private final AuthService auth;
    WebConfig(AuthService auth) { this.auth = auth; }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                String token = request.getHeader("Authorization");
                if (token == null || !token.startsWith("Bearer ") || token.length() > 100) {
                    throw new ApiError(401, "请先登录");
                }
                request.setAttribute("actor", auth.authenticate(token.substring(7)));
                return true;
            }
        }).addPathPatterns("/api/**").excludePathPatterns("/api/health", "/api/auth/config",
            "/api/auth/login", "/api/auth/register", "/api/auth/demo/**");
    }
}

@Component
class PrivacyHeaders extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("Content-Security-Policy",
            "default-src 'self'; script-src 'self' 'wasm-unsafe-eval'; style-src 'self' 'unsafe-inline'; " +
            "worker-src 'self' blob:; img-src 'self' data: blob:; connect-src 'self' blob:; " +
            "object-src 'none'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'");
        if (request.getRequestURI().startsWith("/api/")) {
            response.setHeader("Cache-Control", "no-store");
            if (request.getContentLengthLong() > 512 * 1024) {
                response.sendError(413);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
