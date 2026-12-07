package barchouse_backend.controller;

import barchouse_backend.entity.Resident;
import barchouse_backend.service.ApplicantService;
import barchouse_backend.service.CaptchaService;
import barchouse_backend.service.ResidentService;
import barchouse_backend.service.VisitorLimitService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class RegistrationController {

    private final ResidentService residentService;

    private final CaptchaService captchaService;

    private final VisitorLimitService visitorLimitService;

    private final int registrationsPerHour;

    private final ApplicantService applicantService;

    public RegistrationController(
            ApplicantService applicantService,
            ResidentService residentService,
            CaptchaService captchaService,
            VisitorLimitService visitorLimitService,
            @Value("${barchouse.limits.registrations-per-hour}") int registrationsPerHour) {

        this.applicantService =
                applicantService;

        this.residentService =
                residentService;

        this.captchaService =
                captchaService;

        this.visitorLimitService =
                visitorLimitService;

        this.registrationsPerHour =
                registrationsPerHour;
    }


    // ==========================================
    // RESIDENT REGISTRATION
    // ==========================================

    @PostMapping("/register")
    public ResponseEntity<?> registerResident(
            @RequestBody Map<String, String> registrationData,
            HttpServletRequest request) {

        String visitor = request.getRemoteAddr();


        // ==========================================
        // SPAM PROTECTION
        // ==========================================

        // Honeypot filled in: a bot. Refuse quietly.
        String honeypot = registrationData.get("website");

        if (honeypot != null && !honeypot.isBlank()) {

            return ResponseEntity
                    .badRequest()
                    .body(Map.of("message", "Unable to create profile."));
        }

        if (!visitorLimitService.isAllowed("register", visitor, registrationsPerHour)) {

            return ResponseEntity
                    .status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("message",
                            "Too many profiles created from this connection. "
                                    + "Please try again later."));
        }

        if (!captchaService.verify(registrationData.get("captchaToken"), visitor)) {

            return ResponseEntity
                    .badRequest()
                    .body(Map.of("message",
                            "Please complete the \"I'm human\" check and try again."));
        }

        try {

            String name =
                    registrationData.get("name");

            String email =
                    registrationData.get("email");

            String house =
                    registrationData.get("house");

            String roomNumber =
                    registrationData.get("roomNumber");

            String password =
                    registrationData.get("password");


            // ==========================================
            // BASIC VALIDATION
            // ==========================================

            if (
                    name == null ||
                    name.isBlank() ||

                    email == null ||
                    email.isBlank() ||

                    house == null ||
                    house.isBlank() ||

                    roomNumber == null ||
                    roomNumber.isBlank() ||

                    password == null ||
                    password.isBlank()
            ) {

                return ResponseEntity
                        .badRequest()
                        .body(
                                Map.of(
                                        "message",
                                        "All fields are required."
                                )
                        );
            }


            // ==========================================
            // GENERATE USERNAME
            // ==========================================

            String formattedHouse =
                    house.trim().toUpperCase();

            String formattedRoom =
                    roomNumber.trim();


            // Make single-digit rooms two digits.
            //
            // Example:
            // 1  -> 01
            // 7  -> 07
            // 12 -> 12

            try {

                int room =
                        Integer.parseInt(
                                formattedRoom);

                formattedRoom =
                        String.format(
                                "%02d",
                                room);

            } catch (NumberFormatException e) {

                return ResponseEntity
                        .badRequest()
                        .body(
                                Map.of(
                                        "message",
                                        "Room number must be numeric."
                                )
                        );
            }


            String username =
                    formattedHouse +
                    "-(" +
                    formattedRoom +
                    ")";


            // ==========================================
            // CREATE RESIDENT
            // ==========================================

            Resident resident =
                    new Resident();

            resident.setName(name.trim());

            resident.setEmail(email.trim());

            resident.setHouse(formattedHouse);

            resident.setRoomNumber(formattedRoom);

            resident.setUsername(username);

            resident.setPassword(password);


            // ResidentService will:
            //
            // 1. Check username
            // 2. Encrypt password
            // 3. Set active = false
            // 4. Save resident

            residentService.registerResident(
                    resident);

            visitorLimitService.record(
                    "register", visitor);


            // An applicant with final approval: their documents move
            // to this new resident account, and the applicant sign-in
            // closes (so end that session too).

            if (applicantService.linkNewResident(resident)
                    && request.getSession(false) != null) {

                request.getSession(false).invalidate();
            }


            // ==========================================
            // REGISTRATION SUCCESS
            // ==========================================

            return ResponseEntity.ok(
                    Map.of(
                            "message",
                            "Profile created successfully. " +
                            "Please wait for management approval.",
                            "username",
                            username
                    )
            );


        } catch (RuntimeException e) {

            return ResponseEntity
                    .badRequest()
                    .body(
                            Map.of(
                                    "message",
                                    e.getMessage()
                            )
                    );
        }
    }
}