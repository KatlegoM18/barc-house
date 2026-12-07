package barchouse_backend.service;

import barchouse_backend.entity.Applicant;
import barchouse_backend.entity.ApplicantStage;
import barchouse_backend.entity.Application;
import barchouse_backend.entity.ApplicationStatus;
import barchouse_backend.entity.ChecklistItem;
import barchouse_backend.entity.Document;
import barchouse_backend.entity.Resident;
import barchouse_backend.repository.ApplicantRepository;
import barchouse_backend.repository.ApplicationRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The prospective applicant procedure:
 *
 *  1. Donna approves an application. An applicant account is made
 *     (username like IRENE-(01)-(THANDI)) and they get a one-time link to
 *     choose their password, by email or a link Donna copies.
 *  2. They sign in and upload the checklist documents; Donna accepts or
 *     sends back each one.
 *  3. Donna gives final approval. They create their resident profile, their
 *     documents move across to it, and Donna switches it on as usual.
 */
@Service
public class ApplicantService {

    public static final int SETUP_LINK_DAYS = 7;

    private final ApplicantRepository applicantRepository;

    private final ApplicationRepository applicationRepository;

    private final DocumentService documentService;

    private final EmailNotificationService emailNotificationService;

    private final PasswordEncoder passwordEncoder;

    private final String portalUrl;

    private final SecureRandom random = new SecureRandom();


    public ApplicantService(
            ApplicantRepository applicantRepository,
            ApplicationRepository applicationRepository,
            DocumentService documentService,
            EmailNotificationService emailNotificationService,
            PasswordEncoder passwordEncoder,
            @Value("${barchouse.portal-url}") String portalUrl) {

        this.applicantRepository = applicantRepository;
        this.applicationRepository = applicationRepository;
        this.documentService = documentService;
        this.emailNotificationService = emailNotificationService;
        this.passwordEncoder = passwordEncoder;
        this.portalUrl = portalUrl.replaceAll("/+$", "");
    }


    // ==========================================
    // APPROVAL EMAIL: WHAT DONNA SEES FIRST
    // ==========================================

    public Map<String, Object> approvalDraft(Long applicationId) {

        Application application = getApplication(applicationId);

        Optional<Applicant> existing = applicantRepository.findFirstByApplicationId(applicationId);

        String house = existing.map(Applicant::getHouse)
                .orElse(cleanHouse(application.getResidence(), false));
        String room = existing.map(Applicant::getRoomNumber)
                .orElse(roomFrom(application.getRoom()));

        Map<String, Object> draft = new LinkedHashMap<>();
        draft.put("name", application.getName());
        draft.put("email", application.getEmail());
        draft.put("house", house);
        draft.put("roomNumber", room);
        draft.put("username", existing.map(Applicant::getUsername)
                .orElse(house.isEmpty() || room.isEmpty() ? ""
                        : baseUsername(house, room, application.getName())));
        draft.put("message", emailNotificationService.defaultApprovalMessage(
                house.isEmpty() ? "" : house, room.isEmpty() ? "?" : room));
        draft.put("alreadyApproved", existing.isPresent());
        draft.put("emailReady", emailNotificationService.isConfigured());
        return draft;
    }


    // ==========================================
    // 1. APPROVE
    // ==========================================

    // Returns the applicant, the setup link (so Donna can copy it into
    // WhatsApp if needed) and whether an email went out.
    @Transactional
    public Map<String, Object> approve(
            Long applicationId,
            String house,
            String roomNumber,
            String message,
            boolean sendEmail) {

        Application application = getApplication(applicationId);

        String cleanHouse = cleanHouse(house, true);
        String cleanRoom = cleanRoom(roomNumber);

        Applicant applicant = applicantRepository
                .findFirstByApplicationId(applicationId)
                .orElseGet(Applicant::new);

        // A new username only if they don't have one yet, or the room moved
        boolean roomChanged = applicant.getId() == null
                || !cleanHouse.equals(applicant.getHouse())
                || !cleanRoom.equals(applicant.getRoomNumber());

        applicant.setApplicationId(applicationId);
        applicant.setName(application.getName());
        applicant.setEmail(application.getEmail());
        applicant.setPhone(application.getPhone());
        applicant.setHouse(cleanHouse);
        applicant.setRoomNumber(cleanRoom);

        if (roomChanged) {
            applicant.setUsername(uniqueUsername(cleanHouse, cleanRoom, application.getName()));
        }

        if (applicant.getApprovedAt() == null) {
            applicant.setApprovedAt(LocalDateTime.now());
        }

        String setupLink = newSetupLink(applicant);

        applicantRepository.save(applicant);

        application.setStatus(ApplicationStatus.APPROVED);
        applicationRepository.save(application);

        boolean emailed = sendEmail && emailNotificationService.isConfigured();

        if (emailed) {
            emailNotificationService.sendApplicantApproval(
                    applicant,
                    message == null || message.isBlank()
                            ? emailNotificationService.defaultApprovalMessage(cleanHouse, cleanRoom)
                            : DocumentService.trimTo(message, 4000),
                    setupLink,
                    loginUrl());
        }

        return linkResult(applicant, setupLink, emailed);
    }


    // ==========================================
    // NEW SETUP LINK (lost email, expired link, forgot password)
    // ==========================================

    @Transactional
    public Map<String, Object> resendSetupLink(Long applicantId, boolean sendEmail) {

        Applicant applicant = get(applicantId);

        if (applicant.getStage() == ApplicantStage.MOVED_IN) {
            throw new IllegalArgumentException("This applicant is already a resident.");
        }

        String setupLink = newSetupLink(applicant);
        applicant.setResetRequestedAt(null);
        applicantRepository.save(applicant);

        boolean emailed = sendEmail && emailNotificationService.isConfigured();

        if (emailed) {
            emailNotificationService.sendApplicantApproval(
                    applicant,
                    "Here is a new link to choose your Barc House applicant portal password.",
                    setupLink,
                    loginUrl());
        }

        return linkResult(applicant, setupLink, emailed);
    }


    // ==========================================
    // CHOOSE PASSWORD (from the setup link)
    // ==========================================

    public Optional<Applicant> findBySetupToken(String token) {

        if (token == null || token.isBlank()) return Optional.empty();

        return applicantRepository
                .findBySetupTokenHash(hash(token))
                .filter(a -> a.getSetupTokenExpiresAt() != null
                        && a.getSetupTokenExpiresAt().isAfter(LocalDateTime.now()))
                .filter(a -> a.getStage() != ApplicantStage.MOVED_IN);
    }

    @Transactional
    public String completeSetup(String token, String password) {

        Applicant applicant = findBySetupToken(token)
                .orElseThrow(() -> new IllegalArgumentException(
                        "This link has expired or has already been used. "
                                + "Ask Donna for a new one."));

        PasswordService.checkPasswordLength(password);

        applicant.setPassword(passwordEncoder.encode(password));

        // The link works once
        applicant.setSetupTokenHash(null);
        applicant.setSetupTokenExpiresAt(null);
        applicant.setFailedLoginAttempts(0);
        applicant.setLockedUntil(null);

        applicantRepository.save(applicant);

        return applicant.getUsername();
    }


    // ==========================================
    // 2. CHECKLIST
    // ==========================================

    public Map<String, Object> summary(Applicant applicant) {

        Map<String, Object> checklist = documentService.checklist(applicant);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("id", applicant.getId());
        summary.put("name", applicant.getName());
        summary.put("email", applicant.getEmail());
        summary.put("phone", applicant.getPhone());
        summary.put("house", applicant.getHouse());
        summary.put("roomNumber", applicant.getRoomNumber());
        summary.put("username", applicant.getUsername());
        summary.put("stage", applicant.getStage().name());
        summary.put("passwordSet", applicant.isPasswordSet());
        summary.put("approvedAt", applicant.getApprovedAt());
        summary.put("finalApprovedAt", applicant.getFinalApprovedAt());
        summary.put("resetRequestedAt", applicant.getResetRequestedAt());
        summary.put("residentId", applicant.getResidentId());
        summary.put("done", checklist.get("done"));
        summary.put("waiting", checklist.get("waiting"));
        summary.put("total", checklist.get("total"));
        summary.put("complete", checklist.get("complete"));
        return summary;
    }

    public Map<String, Object> fullView(Applicant applicant) {

        Map<String, Object> view = summary(applicant);
        view.put("checklist", documentService.checklist(applicant));
        return view;
    }

    // The applicant can only switch off optional items (bank statements
    // if they don't pay the rent themselves); management can switch off any.
    @Transactional
    public void setNotNeeded(Applicant applicant, ChecklistItem item, boolean notNeeded, boolean byManagement) {

        if (!byManagement && !item.isOptional()) {
            throw new IllegalArgumentException("This document is needed from everyone.");
        }

        if (notNeeded) {
            applicant.getItemsNotNeeded().add(item);
        } else {
            applicant.getItemsNotNeeded().remove(item);
        }

        applicantRepository.save(applicant);
    }


    // ==========================================
    // 3. FINAL APPROVAL
    // ==========================================

    @Transactional
    public Map<String, Object> finalApprove(Long applicantId, boolean sendEmail) {

        Applicant applicant = get(applicantId);

        if (applicant.getStage() == ApplicantStage.MOVED_IN) {
            throw new IllegalArgumentException("This applicant is already a resident.");
        }

        applicant.setStage(ApplicantStage.FINAL_APPROVED);
        applicant.setFinalApprovedAt(LocalDateTime.now());
        applicantRepository.save(applicant);

        boolean emailed = sendEmail && emailNotificationService.isConfigured();

        if (emailed) {
            emailNotificationService.sendFinalApproval(applicant, loginUrl());
        }

        Map<String, Object> result = summary(applicant);
        result.put("emailSent", emailed);
        return result;
    }

    // Undo, if Donna clicked it too early
    @Transactional
    public Map<String, Object> undoFinalApproval(Long applicantId) {

        Applicant applicant = get(applicantId);

        if (applicant.getStage() == ApplicantStage.FINAL_APPROVED) {
            applicant.setStage(ApplicantStage.DOCUMENTS);
            applicant.setFinalApprovedAt(null);
            applicantRepository.save(applicant);
        }

        return summary(applicant);
    }


    // ==========================================
    // RESIDENT PROFILE CREATED
    // ==========================================

    // Called after someone creates a resident profile. If it matches an
    // applicant with final approval (same email, house and room), their
    // documents move across and the applicant sign-in closes.
    @Transactional
    public boolean linkNewResident(Resident resident) {

        Optional<Applicant> match = applicantRepository
                .findByStage(ApplicantStage.FINAL_APPROVED)
                .stream()
                .filter(a -> a.getHouse().equalsIgnoreCase(resident.getHouse())
                        && a.getRoomNumber().equals(resident.getRoomNumber())
                        && a.getEmail() != null
                        && a.getEmail().trim().equalsIgnoreCase(resident.getEmail().trim()))
                .findFirst();

        if (match.isEmpty()) return false;

        Applicant applicant = match.get();

        for (Document document : documentService.forApplicant(applicant.getId())) {
            document.setResident(resident);
            documentService.save(document);
        }

        applicant.setStage(ApplicantStage.MOVED_IN);
        applicant.setResidentId(resident.getId());
        applicantRepository.save(applicant);

        return true;
    }


    // ==========================================
    // LIST / FIND / REMOVE
    // ==========================================

    public List<Map<String, Object>> listAll() {
        return applicantRepository.findAllByOrderByApprovedAtDesc()
                .stream().map(this::summary).toList();
    }

    public Applicant get(Long id) {
        return applicantRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Applicant not found."));
    }

    public Applicant getByUsername(String username) {
        return applicantRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("Applicant not found."));
    }

    // Removes the applicant and their documents. Documents that already
    // moved to a resident account stay with the resident.
    @Transactional
    public void delete(Long applicantId) {

        Applicant applicant = get(applicantId);

        for (Document document : documentService.forApplicant(applicantId)) {
            if (document.getResident() == null) {
                documentService.delete(document);
            } else {
                document.setApplicant(null);
                documentService.save(document);
            }
        }

        applicantRepository.delete(applicant);
    }

    public String loginUrl() {
        return portalUrl + "/login";
    }


    // ==========================================
    // USERNAMES
    // ==========================================

    // IRENE-(01)-(THANDI): house, room and first name
    static String baseUsername(String house, String room, String name) {

        String first = name == null ? "" : name.trim().split("\\s+")[0];
        first = Normalizer.normalize(first, Normalizer.Form.NFD)
                .replaceAll("[^A-Za-z]", "")
                .toUpperCase(Locale.ROOT);

        if (first.isEmpty()) first = "APPLICANT";
        if (first.length() > 20) first = first.substring(0, 20);

        return house.toUpperCase(Locale.ROOT) + "-(" + room + ")-(" + first + ")";
    }

    private String uniqueUsername(String house, String room, String name) {

        String base = baseUsername(house, room, name);
        String username = base;

        // Two applicants for the same room with the same first name
        for (int n = 2; applicantRepository.existsByUsername(username); n++) {
            username = base.substring(0, base.length() - 1) + n + ")";
        }

        return username;
    }

    private static String cleanHouse(String house, boolean required) {

        String clean = house == null ? "" : house.trim().replaceAll("[^A-Za-z]", "").toUpperCase(Locale.ROOT);

        if (required && clean.isEmpty()) {
            throw new IllegalArgumentException("Please choose the house (Irene or Karoo).");
        }

        return clean;
    }

    private static String cleanRoom(String room) {

        try {
            int number = Integer.parseInt(room == null ? "" : room.trim());
            if (number < 1 || number > 99) throw new NumberFormatException();
            return String.format("%02d", number);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Please enter a room number from 1 to 99.");
        }
    }

    // The website sends rooms like "irene-3" or "Irene Room 14 - ..."
    static String roomFrom(String room) {

        if (room == null) return "";

        Matcher digits = Pattern.compile("(\\d{1,2})").matcher(room);

        return digits.find() ? String.format("%02d", Integer.parseInt(digits.group(1))) : "";
    }


    // ==========================================
    // SETUP LINK CODES
    // The link carries a long random code; only its hash is stored.
    // ==========================================

    private String newSetupLink(Applicant applicant) {

        byte[] bytes = new byte[32];
        random.nextBytes(bytes);

        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        applicant.setSetupTokenHash(hash(token));
        applicant.setSetupTokenExpiresAt(LocalDateTime.now().plusDays(SETUP_LINK_DAYS));

        return portalUrl + "/applicant/setup?code=" + token;
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private Map<String, Object> linkResult(Applicant applicant, String setupLink, boolean emailed) {

        Map<String, Object> result = summary(applicant);
        result.put("setupLink", setupLink);
        result.put("setupLinkExpiresAt", applicant.getSetupTokenExpiresAt());
        result.put("emailSent", emailed);
        return result;
    }

    private Application getApplication(Long id) {
        return applicationRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Application not found."));
    }
}
