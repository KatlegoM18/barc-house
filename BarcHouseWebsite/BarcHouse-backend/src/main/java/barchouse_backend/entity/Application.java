package barchouse_backend.entity;

import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.persistence.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;

@Entity
@Table(name = "applications")
public class Application {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;


    // ==========================================
    // APPLICANT DETAILS
    // ==========================================

    private String name;

    private String phone;

    private String email;

    private String occupation;


    // ==========================================
    // ACCOMMODATION DETAILS
    // ==========================================

    private String residence;

    private String room;


    // ==========================================
    // ADDITIONAL INFORMATION
    // ==========================================

    @Column(columnDefinition = "TEXT")
    private String message;


    // ==========================================
    // APPLICATION STATUS
    // ==========================================

    @Enumerated(EnumType.STRING)
    private ApplicationStatus status =
            ApplicationStatus.NEW;


    // ==========================================
    // SUBMITTED DATE
    // ==========================================

    private LocalDateTime submittedAt;


    // ==========================================
    // DATE OF BIRTH
    // Shown to management with the age worked out;
    // never used to accept or reject automatically.
    // ==========================================

    private LocalDate dateOfBirth;

    public LocalDate getDateOfBirth() {
        return dateOfBirth;
    }

    public void setDateOfBirth(LocalDate dateOfBirth) {
        this.dateOfBirth = dateOfBirth;
    }

    // Age today, for the management dashboard
    @JsonProperty("age")
    public Integer getAge() {
        return dateOfBirth == null ? null
                : Period.between(dateOfBirth, LocalDate.now()).getYears();
    }


    // ==========================================
    // CONSTRUCTOR
    // ==========================================

    public Application() {
    }


    // ==========================================
    // GET ID
    // ==========================================

    public Long getId() {

        return id;
    }


    // ==========================================
    // SET ID
    // ==========================================

    public void setId(Long id) {

        this.id = id;
    }


    // ==========================================
    // GET NAME
    // ==========================================

    public String getName() {

        return name;
    }


    // ==========================================
    // SET NAME
    // ==========================================

    public void setName(String name) {

        this.name = name;
    }


    // ==========================================
    // GET PHONE
    // ==========================================

    public String getPhone() {

        return phone;
    }


    // ==========================================
    // SET PHONE
    // ==========================================

    public void setPhone(String phone) {

        this.phone = phone;
    }


    // ==========================================
    // GET EMAIL
    // ==========================================

    public String getEmail() {

        return email;
    }


    // ==========================================
    // SET EMAIL
    // ==========================================

    public void setEmail(String email) {

        this.email = email;
    }


    // ==========================================
    // GET OCCUPATION
    // ==========================================

    public String getOccupation() {

        return occupation;
    }


    // ==========================================
    // SET OCCUPATION
    // ==========================================

    public void setOccupation(String occupation) {

        this.occupation = occupation;
    }


    // ==========================================
    // GET RESIDENCE
    // ==========================================

    public String getResidence() {

        return residence;
    }


    // ==========================================
    // SET RESIDENCE
    // ==========================================

    public void setResidence(String residence) {

        this.residence = residence;
    }


    // ==========================================
    // GET ROOM
    // ==========================================

    public String getRoom() {

        return room;
    }


    // ==========================================
    // SET ROOM
    // ==========================================

    public void setRoom(String room) {

        this.room = room;
    }


    // ==========================================
    // GET MESSAGE
    // ==========================================

    public String getMessage() {

        return message;
    }


    // ==========================================
    // SET MESSAGE
    // ==========================================

    public void setMessage(String message) {

        this.message = message;
    }


    // ==========================================
    // GET STATUS
    // ==========================================

    public ApplicationStatus getStatus() {

        return status;
    }


    // ==========================================
    // SET STATUS
    // ==========================================

    public void setStatus(
            ApplicationStatus status) {

        this.status = status;
    }


    // ==========================================
    // GET SUBMITTED DATE
    // ==========================================

    public LocalDateTime getSubmittedAt() {

        return submittedAt;
    }


    // ==========================================
    // SET SUBMITTED DATE
    // ==========================================

    public void setSubmittedAt(
            LocalDateTime submittedAt) {

        this.submittedAt = submittedAt;
    }

}