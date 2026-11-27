-- Healthcare consumers no longer use the privileged administrator QR/passkey
-- first-login flow. New registrations set an initial password and are ACTIVE.
-- Existing consumer rows are normalized so a verified OTP can authenticate
-- them without forcing administrator onboarding.
UPDATE auth_user_accounts
SET first_login_setup_required = FALSE,
    account_status = CASE
        WHEN account_status IN ('FIRST_LOGIN_SETUP_REQUIRED', 'PENDING_ACTIVATION')
            THEN 'ACTIVE'
        ELSE account_status
    END,
    updated_at = CURRENT_TIMESTAMP
WHERE user_type = 'HEALTHCARE_USER_CONSUMER'
  AND first_login_setup_required = TRUE;
