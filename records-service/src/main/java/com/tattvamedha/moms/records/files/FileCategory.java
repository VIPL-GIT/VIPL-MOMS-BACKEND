package com.tattvamedha.moms.records.files;

import java.util.List;

/**
 * What a stored file is for. The category decides its size limit, which kinds are accepted, its folder, who may
 * upload it and who may see it. Uploading reuses the permission that edits the owning record.
 */
public enum FileCategory {

    PATIENT_PHOTO("PATIENT", Kind.IMAGE, SizeGroup.PROFILE_PHOTO, "patients/%s/profile", false,
            List.of("healthcare.consumer.update", "healthcare.consumer.create", "healthcare.consumer.manage"), View.PATIENT_CARE),
    STAFF_PHOTO("STAFF", Kind.IMAGE, SizeGroup.PROFILE_PHOTO, "staff/%s/profile", false,
            StaffAuthorities.MANAGE, View.ORGANISATION),
    HOSPITAL_LOGO("HOSPITAL", Kind.IMAGE, SizeGroup.LOGO, "hospitals/%s/logos", false,
            List.of("hospital.profile.manage", "hospital.update"), View.ORGANISATION),
    TENANT_LOGO("TENANT", Kind.IMAGE, SizeGroup.LOGO, "tenants/%s/logos", false,
            List.of("tenant.update"), View.ORGANISATION),
    DEPARTMENT_IMAGE("DEPARTMENT", Kind.IMAGE, SizeGroup.FACILITY_IMAGE, "departments/%s/images", false,
            List.of("department.update", "department.manage", "hospital.internal.manage"), View.ORGANISATION),
    MEDICINE_IMAGE("MEDICINE", Kind.IMAGE, SizeGroup.MEDICINE_IMAGE, "medicines/%s/images", false,
            List.of("medicine.manage", "medicine.update"), View.ORGANISATION),
    PATIENT_DOCUMENT("PATIENT", Kind.IMAGE_OR_PDF, SizeGroup.MEDICAL_DOCUMENT, "patients/%s/documents", true,
            List.of("records.manage"), View.CLINICAL_RECORD),
    STAFF_DOCUMENT("STAFF", Kind.IMAGE_OR_PDF, SizeGroup.CERTIFICATE, "staff/%s/documents", true,
            StaffAuthorities.MANAGE, View.STAFF_RECORD),
    /** Pictures of inventory items, assets and equipment. */
    INVENTORY_IMAGE("INVENTORY_ITEM", Kind.IMAGE, SizeGroup.FACILITY_IMAGE, "inventory/%s/images", false,
            List.of("inventory.master.manage"), View.ORGANISATION),
    /** Supporting files and report PDFs of a laboratory order (never altered, never auto-deleted). */
    LAB_ATTACHMENT("LAB_ORDER", Kind.IMAGE_OR_PDF, SizeGroup.MEDICAL_DOCUMENT, "laboratory/%s/attachments", true,
            List.of("laboratory.result.enter", "laboratory.result.verify"), View.LABORATORY),
    /** Report attachments and supporting non-DICOM files of an imaging order (diagnostic images stay in PACS). */
    IMAGING_ATTACHMENT("IMAGING_ORDER", Kind.IMAGE_OR_PDF, SizeGroup.MEDICAL_DOCUMENT, "radiology/%s/attachments", true,
            List.of("radiology.study.perform", "radiology.report.write", "radiology.report.verify"), View.IMAGING),
    /** ECG tracings and other procedure report files (Phase 21); released to the patient with the verified report. */
    PROCEDURE_ATTACHMENT("PROCEDURE_STUDY", Kind.IMAGE_OR_PDF, SizeGroup.MEDICAL_DOCUMENT, "procedures/%s/attachments", true,
            List.of("procedure.perform", "procedure.report", "procedure.verify"), View.PROCEDURE),
    /**
     * A report from an outside diagnostic centre, uploaded by the patient (MOMS Patient app) or recorded by staff.
     * Never treated as a verified result of this hospital; never altered, never auto-deleted.
     */
    EXTERNAL_REPORT("PATIENT", Kind.IMAGE_OR_PDF, SizeGroup.MEDICAL_DOCUMENT, "patients/%s/external-reports", true,
            List.of("records.manage"), View.EXTERNAL_REPORT),
    /**
     * Store-and-forward telemedicine: ECG tracings, photographs and reports sent with a spoke-to-hub referral. Readable
     * only through telemedicine-service, which allows the referring facility and the hub currently holding the referral
     * (a hospital-wide rule here would hide the file from the hub, or show it to every hospital).
     */
    TELE_ATTACHMENT("TELE_REFERRAL", Kind.IMAGE_OR_PDF, SizeGroup.MEDICAL_DOCUMENT, "telemedicine/%s/attachments", true,
            List.of("treatment.encounter.manage", "appointment.consult", "appointment.checkin"), View.TELEMEDICINE),
    /** Receipts, invoice supporting documents and refund paperwork. */
    BILLING_ATTACHMENT("INVOICE", Kind.IMAGE_OR_PDF, SizeGroup.FINANCIAL_DOCUMENT, "billing/%s/attachments", true,
            List.of("billing.invoice.create", "billing.payment.collect", "billing.refund.approve", "billing.claim.manage"), View.BILLING);

    /** What content is accepted. */
    public enum Kind { IMAGE, IMAGE_OR_PDF }

    /** Which configurable limit applies. */
    public enum SizeGroup { PROFILE_PHOTO, LOGO, FACILITY_IMAGE, MEDICINE_IMAGE, MEDICAL_DOCUMENT, CERTIFICATE, FINANCIAL_DOCUMENT }

    /** Who may see the file once it is attached (always within the same organisation). */
    public enum View { ORGANISATION, PATIENT_CARE, CLINICAL_RECORD, STAFF_RECORD, LABORATORY, IMAGING, PROCEDURE, BILLING, EXTERNAL_REPORT, TELEMEDICINE }

    private final String ownerType;
    private final Kind kind;
    private final SizeGroup sizeGroup;
    private final String folder;
    private final boolean protectedRecord;
    private final List<String> uploadAuthorities;
    private final View view;

    FileCategory(String ownerType, Kind kind, SizeGroup sizeGroup, String folder, boolean protectedRecord,
                 List<String> uploadAuthorities, View view) {
        this.ownerType = ownerType;
        this.kind = kind;
        this.sizeGroup = sizeGroup;
        this.folder = folder;
        this.protectedRecord = protectedRecord;
        this.uploadAuthorities = uploadAuthorities;
        this.view = view;
    }

    public String ownerType() { return ownerType; }
    public Kind kind() { return kind; }
    public SizeGroup sizeGroup() { return sizeGroup; }
    /** Folder under the organisation's directory, with the owner id filled in. */
    public String folder(Object ownerId) { return folder.formatted(ownerId); }
    /** Clinical and legal records: never removed automatically, never altered (no resizing). */
    public boolean protectedRecord() { return protectedRecord; }
    public List<String> uploadAuthorities() { return uploadAuthorities; }
    public View view() { return view; }
    public boolean isPhoto() { return sizeGroup == SizeGroup.PROFILE_PHOTO; }

    static final class StaffAuthorities {
        static final List<String> MANAGE = List.of("administration.staff.update", "administration.staff.manage",
                "administration.manage", "staff.update", "staff.manage", "hospital.internal.manage");
        static final List<String> READ = List.of("administration.read", "administration.staff.read", "staff.read",
                "administration.staff.update", "administration.staff.manage", "administration.manage");

        private StaffAuthorities() {
        }
    }
}
