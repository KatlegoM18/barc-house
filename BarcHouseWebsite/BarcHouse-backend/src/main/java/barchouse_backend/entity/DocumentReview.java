package barchouse_backend.entity;

/**
 * Management's check of a document an applicant or resident uploaded.
 */
public enum DocumentReview {

    WAITING,

    ACCEPTED,

    // Sent back with a note, e.g. "Statement is older than 3 months"
    REJECTED
}
