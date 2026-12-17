package com.akarengin.pulseforge.common.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Lazy;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class ApiKeyFilter extends OncePerRequestFilter {
    private final ApiKeyValidator apiKeyValidator;
    private static final String API_KEY_HEADER = "X-API-Key";
    private static final Pattern WORKSPACE_PATH_PATTERN = Pattern.compile("/api/workspaces/([^/]+)");
    private static final Pattern PROJECT_PATH_PATTERN = Pattern.compile("/projects/([^/]+)");

    private final SecurityErrorWriter errorWriter;

    public ApiKeyFilter(@Lazy ApiKeyValidator apiKeyValidator, SecurityErrorWriter errorWriter) {
        this.apiKeyValidator = apiKeyValidator;
        this.errorWriter = errorWriter;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String requestApiKey = request.getHeader(API_KEY_HEADER);
        String authorization = request.getHeader("Authorization");
        if (requestApiKey != null && authorization != null
                && authorization.startsWith("Bearer ")) {
            errorWriter.write(response, HttpServletResponse.SC_BAD_REQUEST,
                    "Provide either an API key or a Bearer token, not both");
            return;
        }
        if (requestApiKey == null) {
            filterChain.doFilter(request, response);
            return;
        }
        ProjectIdentity projectIdentity = apiKeyValidator.validateApiKey(requestApiKey);
        if (projectIdentity == null) {
            errorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED, "Invalid API key");
            return;
        }
        UUID pathWorkspaceId = extractUuid(request, WORKSPACE_PATH_PATTERN);
        UUID pathProjectId = extractUuid(request, PROJECT_PATH_PATTERN);
        if (pathWorkspaceId != null && !projectIdentity.workspaceId().equals(pathWorkspaceId)) {
            errorWriter.write(response, HttpServletResponse.SC_FORBIDDEN, "API key does not match workspace");
            return;
        }
        if (pathProjectId != null && !projectIdentity.projectId().equals(pathProjectId)) {
            errorWriter.write(response, HttpServletResponse.SC_FORBIDDEN, "API key does not match project");
            return;
        }
        ApiKeyPrincipal principal = new ApiKeyPrincipal(projectIdentity);
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(principal, null,
                List.of(new SimpleGrantedAuthority("EVENT_INGEST")));
        SecurityContextHolder.getContext().setAuthentication(auth);
        filterChain.doFilter(request, response);
    }

    private UUID extractUuid(HttpServletRequest request, Pattern pattern) {
        Matcher matcher = pattern.matcher(request.getRequestURI());
        if (matcher.find()) {
            try {
                return UUID.fromString(matcher.group(1));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
        return null;
    }
}
