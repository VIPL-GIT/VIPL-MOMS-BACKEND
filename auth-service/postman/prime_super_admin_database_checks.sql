-- Run against the Auth Service database after startup.
SELECT id, username, email, mobile_number, user_type, account_status,
       prime_super_admin, email_verified, mobile_verified
FROM auth_user_accounts
WHERE prime_super_admin = TRUE;

SELECT COUNT(*) AS prime_super_admin_count
FROM auth_user_accounts
WHERE prime_super_admin = TRUE;

SELECT r.code, ura.status
FROM auth_user_role_assignments ura
JOIN auth_roles r ON r.id = ura.role_id
JOIN auth_user_accounts u ON u.id = ura.user_account_id
WHERE u.prime_super_admin = TRUE;
