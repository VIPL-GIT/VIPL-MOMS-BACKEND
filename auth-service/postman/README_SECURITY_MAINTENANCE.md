# Security maintenance Postman requests

1. Import `MOMS_Auth_Security_Maintenance.postman_collection.json`.
2. Set `accessToken` after a successful login.
3. Use **Get security maintenance status** after login.
4. When the password has expired the API returns `428 SECURITY_MAINTENANCE_REQUIRED`; use **Change password**.
