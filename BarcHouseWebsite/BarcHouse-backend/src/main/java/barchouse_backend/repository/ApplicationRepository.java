package barchouse_backend.repository;

import barchouse_backend.entity.Application;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ApplicationRepository
        extends JpaRepository<Application, Long> {

    List<Application>
            findAllByOrderBySubmittedAtDesc();

}