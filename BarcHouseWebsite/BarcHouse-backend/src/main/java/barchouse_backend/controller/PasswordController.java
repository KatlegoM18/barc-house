package barchouse_backend.controller;

import barchouse_backend.service.CaptchaService;
import barchouse_backend.service.PasswordService;
import barchouse_backend.service.VisitorLimitService;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Controller
public class PasswordController {

    private final PasswordService passwordService;

    private final CaptchaService captchaService;

    private final VisitorLimitService visitorLimitService;

    private final int resetRequestsPerHour;

    public PasswordController(
            PasswordService passwordService,
            CaptchaService captchaService,
            VisitorLimitService visitorLimitService,
            @Value("${barchouse.limits.reset-requests-per-hour}") int resetRequestsPerHour) {

        this.passwordService = passwordService;
        this.captchaService = captchaService;
        this.visitorLimitService = visitorLimitService;
        this.resetRequestsPerHour = resetRequestsPerHour;
    }


    // ==========================================
    // PAGES
    // ==========================================

    @GetMapping("/forgot-password")
    public String forgotPasswordPage() {
        return "forgot-password";
    }

    @GetMapping("/change-password")
    public String changePasswordPage() {
        return "change-password";
    }


    // ==========================================
    // FORGOT PASSWORD (PUBLIC)
    // ==========================================

    // Always gives the same reply, whether or not the
    // username exists, so usernames can't be checked.
    @PostMapping("/api/auth/forgot-password")
    @ResponseBody
    public ResponseEntity<Map<String, String>> forgotPassword(
            @RequestBody Map<String, String> body,
            HttpServletRequest request) {

        String visitor = request.getRemoteAddr();

        Map<String, String> reply = Map.of(
                "message",
                "If that username exists, Barc House management has been "
                        + "notified and will contact you with a temporary password.");


        // Honeypot filled in: a bot. Same reply, nothing recorded.
        String honeypot = body.get("website");

        if (honeypot != null && !honeypot.isBlank()) {
            return ResponseEntity.ok(reply);
        }

        if (!visitorLimitService.isAllowed("forgot-password", visitor, resetRequestsPerHour)) {
            return ResponseEntity
                    .status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("message",
                            "Too many requests from this connection. Please try again "
                                    + "later, or contact Donna on 083 443 2592."));
        }

        if (!captchaService.verify(body.get("captchaToken"), visitor)) {
            return ResponseEntity
                    .badRequest()
                    .body(Map.of("message",
                            "Please complete the \"I'm human\" check and try again."));
        }

        passwordService.requestReset(body.get("username"));

        visitorLimitService.record("forgot-password", visitor);

        return ResponseEntity.ok(reply);
    }


    // ==========================================
    // CHANGE PASSWORD (SIGNED IN)
    // ==========================================

    @PostMapping("/api/account/change-password")
    @ResponseBody
    public ResponseEntity<Map<String, String>> changePassword(
            @RequestBody Map<String, String> body,
            Authentication authentication) {

        try {

            passwordService.changePassword(
                    authentication.getName(),
                    body.get("currentPassword"),
                    body.get("newPassword"));

            return ResponseEntity.ok(
                    Map.of("message", "Your password has been changed."));

        } catch (IllegalArgumentException e) {

            return ResponseEntity
                    .badRequest()
                    .body(Map.of("message", e.getMessage()));
        }
    }


    // ==========================================
    // MUST CHANGE PASSWORD? (SIGNED IN)
    // ==========================================

    @GetMapping("/api/account/status")
    @ResponseBody
    public Map<String, Object> accountStatus(Authentication authentication) {

        return Map.of(
                "mustChangePassword",
                passwordService.mustChangePassword(authentication.getName()));
    }
}
