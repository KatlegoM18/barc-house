package barchouse_backend.security;

import barchouse_backend.service.PasswordService;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * After management resets a password, the resident signs in with a
 * temporary password. Until they choose a new one, every page sends
 * them to /change-password and every other API call is refused.
 *
 * Created in SecurityConfig (not a @Component), so it only runs
 * inside the security filter chain.
 */
public class PasswordChangeRequiredFilter extends OncePerRequestFilter {

    // Paths still allowed while a password change is pending.
    private static final List<String> ALLOWED_PREFIXES = List.of(
            "/change-password",
            "/api/account/",
            "/logout",
            "/login",
            "/css/",
            "/images/",
            "/js/",
            "/error");

    private final PasswordService passwordService;

    public PasswordChangeRequiredFilter(PasswordService passwordService) {
        this.passwordService = passwordService;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        String path = request.getRequestURI();

        boolean signedIn =
                authentication != null
                        && authentication.isAuthenticated()
                        && !(authentication instanceof AnonymousAuthenticationToken);

        boolean allowed =
                ALLOWED_PREFIXES.stream().anyMatch(path::startsWith)
                        || path.equals("/favicon.ico");

        if (signedIn
                && !allowed
                && passwordService.mustChangePassword(authentication.getName())) {

            if (path.startsWith("/api/")) {
                response.sendError(
                        HttpServletResponse.SC_FORBIDDEN,
                        "Please choose a new password first.");
            } else {
                response.sendRedirect("/change-password");
            }

            return;
        }

        filterChain.doFilter(request, response);
    }
}
