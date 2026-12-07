package barchouse_backend.service;

import barchouse_backend.entity.Resident;
import barchouse_backend.repository.MaintenanceRequestRepository;
import barchouse_backend.repository.ResidentRepository;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ResidentService {

    private final ResidentRepository residentRepository;

    private final MaintenanceRequestRepository
            maintenanceRequestRepository;

    private final DocumentService documentService;

    private final PasswordEncoder passwordEncoder;


    // ==========================================
    // CONSTRUCTOR
    // ==========================================

    public ResidentService(
            ResidentRepository residentRepository,
            MaintenanceRequestRepository maintenanceRequestRepository,
            DocumentService documentService,
            PasswordEncoder passwordEncoder) {

        this.documentService =
                documentService;

        this.residentRepository =
                residentRepository;

        this.maintenanceRequestRepository =
                maintenanceRequestRepository;

        this.passwordEncoder =
                passwordEncoder;
    }


    // ==========================================
    // GET ALL RESIDENTS
    // ==========================================

    public List<Resident> getAllResidents() {

        return residentRepository.findAll();
    }


    // ==========================================
    // GET RESIDENT BY ID
    // ==========================================

    public Resident getResidentById(
            Long id) {

        return residentRepository
                .findById(id)
                .orElseThrow(() ->
                        new RuntimeException(
                                "Resident not found"));
    }


    // ==========================================
    // ADD RESIDENT
    // ==========================================

    public Resident addResident(
            Resident resident) {

        checkDetails(resident);

        if (
                residentRepository
                        .existsByUsername(
                                resident.getUsername())
        ) {

            throw new RuntimeException(
                    "Username already exists");
        }


        checkPasswordLength(resident.getPassword());


        // Management-created residents
        // are active immediately.

        resident.setActive(true);


        // Encrypt password.

        if (
                resident.getPassword() != null &&
                !resident.getPassword().isBlank()
        ) {

            resident.setPassword(
                    passwordEncoder.encode(
                            resident.getPassword()
                    )
            );
        }


        return residentRepository.save(
                resident);
    }


    // ==========================================
    // REGISTER RESIDENT
    // ==========================================

    public Resident registerResident(
            Resident resident) {


        checkDetails(resident);


        // Check username. The message doesn't say the room is
        // taken, so sign-up can't be used to find which rooms
        // have residents (the hourly limit and Cloudflare check
        // also stop anyone trying every room).

        if (
                residentRepository
                        .existsByUsername(
                                resident.getUsername())
        ) {

            throw new RuntimeException(
                    "We couldn't create a profile with these details. If you already " +
                    "have one, sign in or use Forgot password; otherwise contact Donna " +
                    "on 083 443 2592.");
        }


        // Password required.

        if (
                resident.getPassword() == null ||
                resident.getPassword().isBlank()
        ) {

            throw new RuntimeException(
                    "Password is required.");
        }

        checkPasswordLength(resident.getPassword());


        // Encrypt password.

        resident.setPassword(
                passwordEncoder.encode(
                        resident.getPassword()
                )
        );


        // Registration requires
        // Management approval.

        resident.setActive(false);

        resident.setPending(true);


        return residentRepository.save(
                resident);
    }


    // ==========================================
    // PASSWORD LENGTH
    // Same rule as changing or resetting a password.
    // ==========================================

    private void checkPasswordLength(
            String password) {

        PasswordService.checkPasswordLength(password);
    }


    // ==========================================
    // DETAILS: filled in, and sensible lengths
    // (also stops oversized junk being saved)
    // ==========================================

    static void checkDetails(
            Resident resident) {

        if (blank(resident.getName()) || blank(resident.getEmail())
                || blank(resident.getHouse()) || blank(resident.getRoomNumber())) {

            throw new IllegalArgumentException(
                    "Please fill in the name, email, house and room.");
        }

        if (resident.getName().length() > 100) {
            throw new IllegalArgumentException("The name is too long (100 characters at most).");
        }

        if (resident.getEmail().length() > 254
                || !resident.getEmail().trim().matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new IllegalArgumentException("Please check the email address.");
        }

        if (resident.getHouse().length() > 30) {
            throw new IllegalArgumentException("Please choose the house (Irene or Karoo).");
        }

        if (resident.getRoomNumber().length() > 10) {
            throw new IllegalArgumentException("The room number is too long.");
        }

        if (resident.getUsername() != null && resident.getUsername().length() > 40) {
            throw new IllegalArgumentException("The username is too long (40 characters at most).");
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }


    // ==========================================
    // UPDATE RESIDENT
    // ==========================================

    public Resident updateResident(
            Long id,
            Resident updatedResident) {

        Resident resident =
                getResidentById(id);


        // The edited details must pass the same checks
        // (the username doesn't change when editing)

        updatedResident.setUsername(resident.getUsername());

        checkDetails(updatedResident);


        resident.setName(
                updatedResident.getName());


        resident.setEmail(
                updatedResident.getEmail());


        resident.setRoomNumber(
                updatedResident.getRoomNumber());


        resident.setHouse(
                updatedResident.getHouse());


        return residentRepository.save(
                resident);
    }


    // ==========================================
    // DEACTIVATE RESIDENT
    // ==========================================

    public Resident deactivateResident(
            Long id) {

        Resident resident =
                getResidentById(id);


        resident.setActive(false);


        return residentRepository.save(
                resident);
    }


    // ==========================================
    // ACTIVATE RESIDENT
    // ==========================================

    public Resident activateResident(
            Long id) {

        Resident resident =
                getResidentById(id);


        resident.setActive(true);


        // Approving a new profile also
        // takes it out of Pending.

        resident.setPending(false);


        return residentRepository.save(
                resident);
    }


    // ==========================================
    // DELETE RESIDENT
    // ==========================================

    @Transactional
    public void deleteResident(
            Long id) {

        Resident resident =
                getResidentById(id);


        // ==========================================
        // DELETE THEIR DOCUMENTS (and the files)
        // ==========================================

        documentService.deleteAllForResident(
                resident.getId()
        );


        // ==========================================
        // DELETE MAINTENANCE PHOTOS (the files)
        // ==========================================

        maintenanceRequestRepository
                .findByResident(resident)
                .forEach(request ->
                        documentService.deleteStoredFile(
                                request.getPhotoStoredName()));


        // ==========================================
        // DELETE MAINTENANCE REQUESTS FIRST
        // ==========================================

        maintenanceRequestRepository
                .deleteByResident(
                        resident
                );


        // ==========================================
        // DELETE RESIDENT SECOND
        // ==========================================

        residentRepository.delete(
                resident
        );
    }

}