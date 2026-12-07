package barchouse_backend.repository;

import barchouse_backend.entity.Applicant;
import barchouse_backend.entity.ApplicantStage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ApplicantRepository extends JpaRepository<Applicant, Long> {

    boolean existsByUsername(String username);

    Optional<Applicant> findByUsername(String username);

    Optional<Applicant> findBySetupTokenHash(String setupTokenHash);

    Optional<Applicant> findFirstByApplicationId(Long applicationId);

    List<Applicant> findAllByOrderByApprovedAtDesc();

    List<Applicant> findByStage(ApplicantStage stage);
}
