package barchouse_backend.controller;

import barchouse_backend.entity.Enquiry;
import barchouse_backend.repository.EnquiryRepository;
import barchouse_backend.service.CaptchaService;
import barchouse_backend.service.EmailNotificationService;
import barchouse_backend.service.VisitorLimitService;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * The "Send an enquiry" form on the Irene and Karoo pages, and
 * management's list of enquiries on the dashboard.
 *
 * Same spam protection as applications: honeypot, a per-visitor limit,
 * length limits and the Cloudflare "I'm human" check.
 */
@RestController
public class EnquiryController {

    private final EnquiryRepository enquiryRepository;

    private final CaptchaService captchaService;

    private final VisitorLimitService visitorLimitService;

    private final EmailNotificationService emailNotificationService;

    private final int enquiriesPerHour;


    public EnquiryController(
            EnquiryRepository enquiryRepository,
            CaptchaService captchaService,
            VisitorLimitService visitorLimitService,
            EmailNotificationService emailNotificationService,
            @Value("${barchouse.limits.enquiries-per-hour}") int enquiriesPerHour) {

        this.enquiryRepository = enquiryRepository;
        this.captchaService = captchaService;
        this.visitorLimitService = visitorLimitService;
        this.emailNotificationService = emailNotificationService;
        this.enquiriesPerHour = enquiriesPerHour;
    }


    // ==========================================
    // WHAT THE PUBLIC FORM MAY SEND
    // ==========================================

    public record EnquiryRequest(
            String name,
            String email,
            String phone,
            String institution,
            String residence,
            String message,
            String captchaToken,   // Cloudflare Turnstile token
            String website) {      // honeypot: hidden, people leave it empty
    }


    // ==========================================
    // SEND AN ENQUIRY (PUBLIC)
    // ==========================================

    @PostMapping("/api/enquiries")
    @CrossOrigin(origins = {
            "https://barchouse.co.za",
            "https://www.barchouse.co.za",
            "http://127.0.0.1:5500",
            "http://localhost:5500",
            "http://127.0.0.1:5173",
            "http://localhost:5173"
    })
    public ResponseEntity<Map<String, String>> send(
            @RequestBody EnquiryRequest form,
            HttpServletRequest request) {

        String visitor = request.getRemoteAddr();
        Map<String, String> thanks = Map.of("message", "Enquiry received.");


        // 1. Honeypot filled in: a bot. Pretend it worked, save nothing.
        if (form.website() != null && !form.website().isBlank()) {
            return ResponseEntity.ok(thanks);
        }


        // 2. Too many from this visitor in the last hour
        if (!visitorLimitService.isAllowed("enquiry", visitor, enquiriesPerHour)) {
            return ResponseEntity
                    .status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("message",
                            "You've sent several enquiries already. Please try again "
                                    + "later, or WhatsApp us on 083 443 2592."));
        }


        // 3. Filled in, and sensible lengths
        String problem = firstProblem(form);
        if (problem != null) {
            return ResponseEntity.badRequest().body(Map.of("message", problem));
        }


        // 4. Cloudflare "I'm human" check
        if (!captchaService.verify(form.captchaToken(), visitor)) {
            return ResponseEntity
                    .badRequest()
                    .body(Map.of("message",
                            "Please complete the \"I'm human\" check and try again."));
        }


        Enquiry enquiry = new Enquiry();
        enquiry.setName(form.name().trim());
        enquiry.setEmail(form.email().trim());
        enquiry.setPhone(trim(form.phone()));
        enquiry.setInstitution(trim(form.institution()));
        enquiry.setResidence(residenceName(form.residence()));
        enquiry.setMessage(form.message().trim());
        enquiry.setSubmittedAt(LocalDateTime.now());

        Enquiry saved = enquiryRepository.save(enquiry);

        visitorLimitService.record("enquiry", visitor);

        // Email Donna in the background; the enquiry is saved either way
        emailNotificationService.sendNewEnquiryAlert(saved);

        return ResponseEntity.ok(thanks);
    }


    // ==========================================
    // MANAGEMENT
    // ==========================================

    @GetMapping("/api/management/enquiries")
    public List<Enquiry> list() {
        return enquiryRepository.findAllByOrderBySubmittedAtDesc();
    }

    @PutMapping("/api/management/enquiries/{id}/answered")
    public ResponseEntity<Enquiry> markAnswered(@PathVariable Long id, @RequestParam boolean value) {

        return enquiryRepository.findById(id)
                .map(enquiry -> {
                    enquiry.setAnsweredAt(value ? LocalDateTime.now() : null);
                    return ResponseEntity.ok(enquiryRepository.save(enquiry));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/api/management/enquiries/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {

        if (!enquiryRepository.existsById(id)) {
            return ResponseEntity.notFound().build();
        }

        enquiryRepository.deleteById(id);
        return ResponseEntity.noContent().build();
    }


    // ==========================================
    // HELPERS
    // ==========================================

    private static String firstProblem(EnquiryRequest form) {

        if (blank(form.name()) || blank(form.email()) || blank(form.message())) {
            return "Please fill in your name, email and message.";
        }

        if (!form.email().trim().matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            return "Please check your email address.";
        }

        if (tooLong(form.name(), 100))        return "Your name is too long (100 characters at most).";
        if (tooLong(form.email(), 254))       return "Your email address is too long.";
        if (tooLong(form.phone(), 30))        return "Your phone number is too long.";
        if (tooLong(form.institution(), 100)) return "Your institution is too long (100 characters at most).";
        if (tooLong(form.message(), 2000))    return "Your message is too long (2,000 characters at most).";

        return null;
    }

    // Only the two residences; anything else is left empty
    private static String residenceName(String value) {

        if (value == null) return null;

        String clean = value.trim();

        if (clean.equalsIgnoreCase("Irene")) return "Irene";
        if (clean.equalsIgnoreCase("Karoo")) return "Karoo";

        return null;
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static boolean tooLong(String value, int max) {
        return value != null && value.length() > max;
    }

    private static String trim(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
