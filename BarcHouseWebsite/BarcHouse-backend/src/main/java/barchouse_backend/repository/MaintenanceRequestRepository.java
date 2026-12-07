package barchouse_backend.repository;

import barchouse_backend.entity.MaintenanceRequest;
import barchouse_backend.entity.Resident;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface MaintenanceRequestRepository
        extends JpaRepository<MaintenanceRequest, Long> {


    // ==========================================
    // FIND REQUESTS BY RESIDENT
    // ==========================================

    List<MaintenanceRequest> findByResident(
            Resident resident
    );


    // ==========================================
    // DELETE REQUESTS BY RESIDENT
    // ==========================================

    @Modifying
    @Query(
        "DELETE FROM MaintenanceRequest m " +
        "WHERE m.resident = :resident"
    )
    void deleteByResident(
            @Param("resident")
            Resident resident
    );

}