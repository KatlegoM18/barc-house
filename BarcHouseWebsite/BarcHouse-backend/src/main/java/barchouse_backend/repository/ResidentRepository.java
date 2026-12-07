package barchouse_backend.repository;

import barchouse_backend.entity.Resident;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ResidentRepository extends JpaRepository<Resident, Long> {

    boolean existsByUsername(String username);

    Optional<Resident> findByUsername(String username);
}