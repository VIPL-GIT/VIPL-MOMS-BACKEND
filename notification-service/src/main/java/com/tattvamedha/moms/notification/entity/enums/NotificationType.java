package com.tattvamedha.moms.notification.entity.enums;

public enum NotificationType {
    REGISTRATION_OTP("AUTH_REGISTRATION_OTP", true),
    LOGIN_OTP("AUTH_LOGIN_OTP", true),
    FIRST_LOGIN_OTP("AUTH_FIRST_LOGIN_OTP", true),
    PASSWORD_RESET_OTP("AUTH_PASSWORD_RESET_OTP", true),
    CONTACT_VERIFICATION_OTP("AUTH_CONTACT_VERIFICATION_OTP", true),
    CONTACT_CHANGE_OLD_OTP("AUTH_CONTACT_CHANGE_OLD_OTP", true),
    CONTACT_CHANGE_NEW_OTP("AUTH_CONTACT_CHANGE_NEW_OTP", true),
    STAFF_ACCOUNT_CREATED("STAFF_ACCOUNT_CREATED", true),
    APPOINTMENT_CONFIRMED("APPOINTMENT_CONFIRMED", false),
    APPOINTMENT_REMINDER("APPOINTMENT_REMINDER", false),
    APPOINTMENT_CANCELLED("APPOINTMENT_CANCELLED", false),
    LAB_REPORT_READY("LAB_REPORT_READY", false),
    PRESCRIPTION_READY("PRESCRIPTION_READY", false),
    PAYMENT_RECEIPT("PAYMENT_RECEIPT", false),
    EMERGENCY_ALERT("EMERGENCY_ALERT", true),
    PATIENT_LINK_OTP("PATIENT_LINK_OTP", true),
    // Safety notice to the hospital record's own mobile/email when the record is linked to a patient app account.
    PATIENT_APP_LINKED("PATIENT_APP_LINKED", true),
    // Patient app (5 Dec 2026): a visit or discharge summary is ready; a hospital stay began or ended. In-app messages
    // name the patient (a family account can tell who it is about); push text never does.
    RECORD_SUMMARY_READY("RECORD_SUMMARY_READY", false),
    ADMISSION_UPDATE("ADMISSION_UPDATE", false),
    // Front desk: "your hospital record is ready, see it in the Swastya app".
    PATIENT_APP_INVITATION("PATIENT_APP_INVITATION", false),
    // Organisation subscription and hospital licence messages (tenant-service). Account messages: always sent.
    SUBSCRIPTION_NOTICE("SUBSCRIPTION_NOTICE", true),
    SECURITY_ALERT("AUTH_SECURITY_ALERT_IN_APP", true),
    CONTACT_CHANGED("AUTH_CONTACT_CHANGED_IN_APP", true),
    NEW_LOGIN("AUTH_NEW_LOGIN_IN_APP", true),
    PASSWORD_CHANGED("AUTH_PASSWORD_CHANGED_IN_APP", true),
    // Staff app alerts (MOMS Staff). Push text never names the patient, test or medicine.
    STAFF_TASK_ASSIGNED("STAFF_TASK_ASSIGNED", false),
    STAFF_WORKLIST_ITEM("STAFF_WORKLIST_ITEM", false),
    STAFF_SHIFT_ASSIGNED("STAFF_SHIFT_ASSIGNED", false),
    STAFF_APPROVAL_REQUIRED("STAFF_APPROVAL_REQUIRED", false),
    STAFF_LEAVE_DECIDED("STAFF_LEAVE_DECIDED", false),
    STAFF_LEAVE_WITHDRAWN("STAFF_LEAVE_WITHDRAWN", false),
    INVENTORY_ALERT("INVENTORY_ALERT", false),
    GENERAL("GENERAL", false);

    private final String defaultTemplateCode;
    private final boolean mandatory;
    NotificationType(String defaultTemplateCode, boolean mandatory) {
        this.defaultTemplateCode = defaultTemplateCode; this.mandatory = mandatory;
    }
    public String defaultTemplateCode() { return defaultTemplateCode; }
    public boolean isMandatory() { return mandatory; }
}
