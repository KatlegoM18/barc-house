package barchouse_backend.entity;

/**
 * The "Documents needed for new students" checklist (Document Checklist
 * 2026). Each item is something the applicant uploads. Items with a form
 * are ones Barc House provides for signing: management uploads the form,
 * the applicant downloads it, signs it and uploads the signed copy.
 */
public enum ChecklistItem {

    LEASE_AGREEMENT(
            "Lease Agreement",
            "Download your lease, sign it and upload the signed copy.",
            true, false),

    SURETY_LEASE_PAGES(
            "Pages 11 and 22 signed by Surety (Compulsory)",
            "Pages 11 and 22 of your lease, signed by your surety.",
            false, false),

    ADDENDUM_A(
            "Signed Addendum A",
            "Download Addendum A, sign it and upload the signed copy.",
            true, false),

    TENANT_ID(
            "Certified ID of tenant or valid permit",
            "A certified copy of your ID, or your valid permit.",
            false, false),

    SURETY_ID(
            "Surety's certified copy of ID or valid permit",
            "A certified copy of your surety's ID, or their valid permit.",
            false, false),

    INTERNET_AGREEMENT(
            "Signed Internet Agreement",
            "Download the internet agreement, sign it and upload the signed copy.",
            true, false),

    BANKING_DETAIL_LETTER(
            "Signed Banking Detail Letter",
            "Download the banking detail letter, sign it and upload the signed copy.",
            true, false),

    TENANT_BANK_STATEMENTS(
            "3 months of bank statements (if you pay rent yourself)",
            "Recent, no older than 3 months. Only needed if you are paying "
                    + "the rent independently.",
            false, true),

    SURETY_BANK_STATEMENTS(
            "3 months of your surety's bank statements",
            "Recent, no older than 3 months.",
            false, false),

    TENANT_PROOF_OF_ADDRESS(
            "Proof of your current address",
            "Recent, no older than 3 months.",
            false, false),

    SURETY_PROOF_OF_ADDRESS(
            "Surety's proof of address",
            "Recent, no older than 3 months.",
            false, false),

    PROOF_OF_STUDY_OR_WORK(
            "Student card, letter of registration, internship letter or work contract",
            "Your 2026 student card, a letter of registration, a letter from "
                    + "the company you're doing your internship with, or your "
                    + "work contract if you're employed.",
            false, false),

    PERSONAL_INFO_PAGE(
            "Personal Info Page",
            "Download the personal info page, fill it in and upload it.",
            true, false),

    INVENTORY(
            "Inventory (for new tenants)",
            "Download the inventory, check it against your room, sign it and upload it.",
            true, false);


    private final String label;

    private final String help;

    private final boolean hasForm;

    private final boolean optional;


    ChecklistItem(String label, String help, boolean hasForm, boolean optional) {
        this.label = label;
        this.help = help;
        this.hasForm = hasForm;
        this.optional = optional;
    }

    public String getLabel() {
        return label;
    }

    public String getHelp() {
        return help;
    }

    // Barc House provides a form for this item
    public boolean isHasForm() {
        return hasForm;
    }

    // The applicant may mark it "not needed" themselves
    public boolean isOptional() {
        return optional;
    }
}
