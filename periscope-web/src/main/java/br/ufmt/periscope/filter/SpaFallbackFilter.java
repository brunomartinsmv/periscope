package br.ufmt.periscope.filter;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.Set;

/**
 * Serves {@code /app/index.html} for client-side routes of the React SPA
 * when the requested path under {@code /app/} is not an existing static asset.
 * Does not interfere with {@code /rest/*}.
 */
@WebFilter(urlPatterns = {"/app/*"})
public class SpaFallbackFilter implements Filter {

    private static final Set<String> STATIC_EXTENSIONS = Set.of(
            "js", "css", "map", "ico", "png", "jpg", "jpeg", "gif", "svg",
            "webp", "woff", "woff2", "ttf", "eot", "json", "txt", "html");

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        String path = req.getRequestURI().substring(req.getContextPath().length());

        if (isStaticAsset(path) || path.equals("/app") || path.equals("/app/") || path.equals("/app/index.html")) {
            chain.doFilter(request, response);
            return;
        }

        String resourcePath = path.startsWith("/") ? path : "/" + path;
        if (req.getServletContext().getResource(resourcePath) != null) {
            chain.doFilter(request, response);
            return;
        }

        RequestDispatcher dispatcher = req.getRequestDispatcher("/app/index.html");
        dispatcher.forward(request, response);
    }

    private static boolean isStaticAsset(String path) {
        int dot = path.lastIndexOf('.');
        if (dot < 0) {
            return false;
        }
        return STATIC_EXTENSIONS.contains(path.substring(dot + 1).toLowerCase());
    }
}
