-- A department created by mistake can now be deleted permanently. Its status history must survive that, as the
-- audit log already does, so the history keeps the department id without a foreign key.
DO $$
DECLARE c text;
BEGIN
  FOR c IN SELECT conname FROM pg_constraint
           WHERE conrelid = 'department_status_history'::regclass AND contype = 'f'
             AND confrelid = 'departments'::regclass
  LOOP
    EXECUTE format('ALTER TABLE department_status_history DROP CONSTRAINT %I', c);
  END LOOP;
END $$;
