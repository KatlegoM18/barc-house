package barchouse_backend.controller;

import barchouse_backend.entity.Application;
import barchouse_backend.entity.ApplicationStatus;
import barchouse_backend.service.ApplicationService;
import barchouse_backend.service.CaptchaService;
import barchouse_backend.service.VisitorLimitService;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/applications")
@CrossOrigin(origins = {
        "https://barchouse.co.za",
        "https://www.barchouse.co.za",
        "http://127.0.0.1:5500",
        "http://localhost:5500",
        "http://127.0.0.1:5173",
        "http://localhost:5173"
})
public class ApplicationController {


    private final ApplicationService applicationService;

    private final CaptchaService captchaService;

    private final VisitorLimitService visitorLimitService;

    private final int applicationsPerHour;


    // ==========================================
    // CONSTRUCTOR
    // ==========================================

    public ApplicationController(
            ApplicationService applicationService,
            CaptchaService captchaService,
            VisitorLimitService visitorLimitService,
            @Value("${barchouse.limits.applications-per-hour}") int applicationsPerHour) {

        this.applicationService =
                applicationService;

        this.captchaService =
                captchaService;

        this.visitorLimitService =
                visitorLimitService;

        this.applicationsPerHour =
                applicationsPerHour;
    }


    // ==========================================
    // WHAT THE PUBLIC FORM MAY SEND
    // Only these fields are accepted, so visitors
    // can't set the id, status or date.
    // ==========================================

    public record ApplicationRequest(
            String name,
            String dateOfBirth,    // "YYYY-MM-DD", from the form's date picker
            String phone,
            String email,
            String occupation,
            String residence,
            String room,
            String message,
            String captchaToken,   // Cloudflare Turnstile token
            String website) {      // honeypot: hidden, people leave it empty
    }


    // ==========================================
    // SUBMIT APPLICATION (PUBLIC)
    // ==========================================

    @PostMapping
    public ResponseEntity<?>
            submitApplication(
                    @RequestBody ApplicationRequest form,
                    HttpServletRequest request) {

        String visitor = request.getRemoteAddr();


        // 1. Honeypot filled in: a bot. Pretend it worked, save nothing.
        if (form.website() != null && !form.website().isBlank()) {
            return ResponseEntity.ok(Map.of("message", "Application received."));
        }


        // 2. Too many from this visitor in the last hour
        if (!visitorLimitService.isAllowed("application", visitor, applicationsPerHour)) {
            return ResponseEntity
                    .status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("message",
                            "You've sent several applications already. Please try again "
                                    + "later, or WhatsApp us on 083 443 2592."));
        }


        // 3. Sensible lengths (also stops oversized spam)
        String tooLong = firstTooLong(form);
        if (tooLong != null) {
            return ResponseEntity
                    .badRequest()
                    .body(Map.of("message", tooLong));
        }


        // A real date of birth (saved for management to see; it never
        // decides the application by itself)
        LocalDate dateOfBirth = parseDateOfBirth(form.dateOfBirth());
        if (dateOfBirth == null) {
            return ResponseEntity
                    .badRequest()
                    .body(Map.of("message", "Please check your date of birth."));
        }


        // 4. Cloudflare "I'm human" check
        if (!captchaService.verify(form.captchaToken(), visitor)) {
            return ResponseEntity
                    .badRequest()
                    .body(Map.of("message",
                            "Please complete the \"I'm human\" check and try again."));
        }


        Application application = new Application();
        application.setName(trim(form.name()));
        application.setDateOfBirth(dateOfBirth);
        application.setPhone(trim(form.phone()));
        application.setEmail(trim(form.email()));
        application.setOccupation(trim(form.occupation()));
        application.setResidence(trim(form.residence()));
        application.setRoom(trim(form.room()));
        application.setMessage(trim(form.message()));

        Application saved = applicationService.submitApplication(application);

        visitorLimitService.record("application", visitor);

        return ResponseEntity.ok(saved);
    }


    // ==========================================
    // HELPERS
    // ==========================================

    private static String firstTooLong(ApplicationRequest form) {

        if (tooLong(form.name(), 100))       return "Your name is too long (100 characters at most).";
        if (tooLong(form.phone(), 30))       return "Your phone number is too long.";
        if (tooLong(form.email(), 254))      return "Your email address is too long.";
        if (tooLong(form.occupation(), 100)) return "Your occupation is too long (100 characters at most).";
        if (tooLong(form.residence(), 50))   return "Please choose a residence from the list.";
        if (tooLong(form.room(), 100))       return "Please choose a room from the list.";
        if (tooLong(form.message(), 2000))   return "Your message is too long (2,000 characters at most).";

        return null;
    }

    // A date between 1920 and today, or null if it isn't one
    private static LocalDate parseDateOfBirth(String value) {

        if (value == null || value.isBlank()) return null;

        try {
            LocalDate date = LocalDate.parse(value.trim());
            boolean possible = !date.isAfter(LocalDate.now())
                    && !date.isBefore(LocalDate.of(1920, 1, 1));
            return possible ? date : null;
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static boolean tooLong(String value, int max) {
        return value != null && value.length() > max;
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }


    // ==========================================
    // GET ALL APPLICATIONS
    // ==========================================

    @GetMapping
    public ResponseEntity<List<Application>>
            getAllApplications() {

        return ResponseEntity.ok(
                applicationService
                        .getAllApplications()
        );
    }


    // ==========================================
    // GET APPLICATION BY ID
    // ==========================================

    @GetMapping("/{id}")
    public ResponseEntity<Application>
            getApplicationById(
                    @PathVariable Long id) {

        return ResponseEntity.ok(
                applicationService
                        .getApplicationById(id)
        );
    }


    // ==========================================
    // UPDATE APPLICATION STATUS
    // ==========================================

    @PutMapping("/{id}/status")
    public ResponseEntity<Application>
            updateApplicationStatus(
                    @PathVariable Long id,
                    @RequestParam ApplicationStatus status) {

        return ResponseEntity.ok(
                applicationService
                        .updateStatus(
                                id,
                                status
                        )
        );
    }

}