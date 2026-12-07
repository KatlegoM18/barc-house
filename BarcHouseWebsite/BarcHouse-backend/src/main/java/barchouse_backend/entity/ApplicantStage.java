package barchouse_backend.entity;

/**
 * Where an approved applicant is in the move-in procedure.
 */
public enum ApplicantStage {

    // Approved; uploading the checklist documents
    DOCUMENTS,

    // Donna has given final approval; they can create their resident profile
    FINAL_APPROVED,

    // Resident profile created; documents moved across, applicant sign-in closed
    MOVED_IN
}
