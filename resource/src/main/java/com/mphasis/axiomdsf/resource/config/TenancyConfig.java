package com.mphasis.axiomdsf.resource.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import javax.sql.DataSource;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.StreamUtils;

import com.mphasis.axiomdsf.persistence.tenancy.PerUserDataSource;
import com.mphasis.axiomdsf.persistence.tenancy.UserContext;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Wires per-operator database isolation.
 *
 * <p>Replaces the single application-wide DataSource with one that routes to
 * {@code data/users/<operator>/axiomdsf.db}, chosen from the {@code X-Axiom-User}
 * header the console sends on every call.
 */
@Configuration
public class TenancyConfig {

    /** Header the Angular console attaches to every API request. */
    public static final String USER_HEADER = "X-Axiom-User";

    @Bean
    @Primary
    public DataSource dataSource() throws IOException {
        String schema;
        try (var in = new ClassPathResource("schema.sql").getInputStream()) {
            schema = StreamUtils.copyToString(in, StandardCharsets.UTF_8);
        }
        return new PerUserDataSource(schema);
    }

    /**
     * Bind the operator for the life of the request, and always clear it —
     * Tomcat reuses threads, so a leaked value would hand the next request
     * somebody else's database.
     */
    @Bean
    public FilterRegistrationBean<OncePerRequestFilter> userContextFilter() {
        OncePerRequestFilter filter = new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request,
                                            HttpServletResponse response,
                                            FilterChain chain) throws ServletException, IOException {
                try {
                    UserContext.set(request.getHeader(USER_HEADER));
                    chain.doFilter(request, response);
                } finally {
                    UserContext.clear();
                }
            }
        };
        FilterRegistrationBean<OncePerRequestFilter> reg = new FilterRegistrationBean<>(filter);
        reg.addUrlPatterns("/*");
        reg.setOrder(1);
        return reg;
    }
}
