-- Role descriptions are shown in the portal; they should describe the role, not the internal service that manages it.
UPDATE auth_roles
SET description = upper(left(regexp_replace(description, '^Administration-managed ', ''), 1))
                  || substr(regexp_replace(description, '^Administration-managed ', ''), 2),
    updated_at  = NOW()
WHERE description LIKE 'Administration-managed %';

UPDATE auth_roles
SET description = 'Full sign-in, user and access administration role',
    updated_at  = NOW()
WHERE description = 'Full Auth Service administration role';
