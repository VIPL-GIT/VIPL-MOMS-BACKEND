-- One person may have a patient (Swastya app) account and a staff account with the same mobile number or email:
-- a doctor or nurse is often also a patient. Each mobile and email stays unique WITHIN each kind of account, so
-- sign-in still finds exactly one account: the Swastya app looks among patient accounts, the web portal and the
-- MOMS Staff app among staff and administrator accounts. Usernames stay unique across all accounts.
ALTER TABLE auth_user_accounts DROP CONSTRAINT IF EXISTS auth_user_accounts_normalized_email_key;
ALTER TABLE auth_user_accounts DROP CONSTRAINT IF EXISTS auth_user_accounts_normalized_mobile_key;
ALTER TABLE auth_user_accounts DROP CONSTRAINT IF EXISTS auth_user_accounts_mobile_number_key;

CREATE UNIQUE INDEX IF NOT EXISTS ux_auth_user_email_patient ON auth_user_accounts (normalized_email)
    WHERE user_type = 'HEALTHCARE_USER_CONSUMER' AND normalized_email IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS ux_auth_user_email_workforce ON auth_user_accounts (normalized_email)
    WHERE user_type <> 'HEALTHCARE_USER_CONSUMER' AND normalized_email IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS ux_auth_user_mobile_patient ON auth_user_accounts (normalized_mobile)
    WHERE user_type = 'HEALTHCARE_USER_CONSUMER' AND normalized_mobile IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS ux_auth_user_mobile_workforce ON auth_user_accounts (normalized_mobile)
    WHERE user_type <> 'HEALTHCARE_USER_CONSUMER' AND normalized_mobile IS NOT NULL;
