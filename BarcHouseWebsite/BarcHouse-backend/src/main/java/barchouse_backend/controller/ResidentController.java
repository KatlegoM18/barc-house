package barchouse_backend.controller;

import barchouse_backend.entity.Resident;
import barchouse_backend.repository.ResidentRepository;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/resident")
public class ResidentController {

    private final ResidentRepository residentRepository;

    public ResidentController(ResidentRepository residentRepository) {
        this.residentRepository = residentRepository;
    }

    @GetMapping("/me")
    public Map<String, Object> getCurrentResident(
            Authentication authentication) {

        String username = authentication.getName();

        Resident resident = residentRepository
                .findByUsername(username)
                .orElseThrow(() ->
                        new RuntimeException("Resident not found"));

        return Map.of(
                "id", resident.getId(),
                "name", resident.getName(),
                "email", resident.getEmail(),
                "house", resident.getHouse(),
                "roomNumber", resident.getRoomNumber(),
                "username", resident.getUsername()
        );
    }
}