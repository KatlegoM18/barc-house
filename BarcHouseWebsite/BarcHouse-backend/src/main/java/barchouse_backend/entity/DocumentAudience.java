package barchouse_backend.entity;

/**
 * Who can see a document.
 */
public enum DocumentAudience {

    // One applicant and/or resident (the document's owner)
    PERSON,

    // A form from Barc House for every applicant (e.g. Addendum A)
    ALL_APPLICANTS,

    // A document from Barc House for every resident (e.g. new house rules)
    ALL_RESIDENTS
}
