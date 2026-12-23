package com.saco.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.regex.Pattern;

/** On a public server only the console and the addresses it uses can be reached. */
@Component
@ConditionalOnProperty(name = "saco.online", havingValue = "true")
public class OnlineAccess extends OncePerRequestFilter {

    private static final long MAX_BODY = 4_000_000;   // bytes
    private static final Pattern PAGES = Pattern.compile("/|/index\\.html|/assets/[^/]+");
    private static final Pattern API = Pattern.compile(
            "/api/v1/(health|environment|optimize|lessons|(jobs|comparisons|sensitivity)(/.*)?)");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String path = request.getServletPath();
        boolean reads = "GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod());
        if (!API.matcher(path).matches() && !(reads && PAGES.matcher(path).matches()))
            response.setStatus(404);
        else if (request.getContentLengthLong() > MAX_BODY)
            response.setStatus(413);
        else
            chain.doFilter(request, response);
    }
}
