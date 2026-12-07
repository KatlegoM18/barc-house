package barchouse_backend.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class LoginController {

    // Public website address for "Back to Barc House"
    // (set barchouse.site-url in application.properties)
    @Value("${barchouse.site-url:http://127.0.0.1:5500/index.html}")
    private String siteUrl;

    @GetMapping("/login")
    public String login(Model model) {
        model.addAttribute("siteUrl", siteUrl);
        return "login";
    }
}
