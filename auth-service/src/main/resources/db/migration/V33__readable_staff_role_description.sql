-- The base staff role's description is shown to administrators; describe what it gives, not how it is built.
UPDATE auth_roles
SET description = 'Basic access every staff member has; job permissions come from their other roles',
    updated_at  = NOW()
WHERE description = 'Base staff role; add business permissions through service-specific roles';
