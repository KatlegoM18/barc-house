package barchouse_backend.controller;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class HomeController {

    @GetMapping("/")
    public String home(Authentication authentication) {

        if (hasRole(authentication, "ROLE_MANAGEMENT")) {
            return "management";
        }

        // Prospective applicants only see their document checklist
        if (hasRole(authentication, "ROLE_APPLICANT")) {
            return "applicant";
        }

        return "resident";
    }

    @GetMapping("/maintenance")
    public String maintenance() {
        return "maintenance";
    }

    private static boolean hasRole(Authentication authentication, String role) {
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals(role));
    }
}
