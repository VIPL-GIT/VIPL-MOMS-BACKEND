-- Phase 18: doctor schedules use a real consultation room from the hospital facility register, and every
-- appointment keeps the location of the session it was booked into (a rescheduled appointment takes the new one).
ALTER TABLE doctor_schedules ADD COLUMN IF NOT EXISTS room_id UUID;
ALTER TABLE doctor_schedules ADD COLUMN IF NOT EXISTS location_label VARCHAR(600);
ALTER TABLE doctor_schedules ADD COLUMN IF NOT EXISTS room_capacity INTEGER NOT NULL DEFAULT 1;
ALTER TABLE doctor_schedules DROP CONSTRAINT IF EXISTS ck_doctor_schedules_room_capacity;
ALTER TABLE doctor_schedules ADD CONSTRAINT ck_doctor_schedules_room_capacity CHECK (room_capacity >= 1);
CREATE INDEX IF NOT EXISTS idx_doctor_schedules_room ON doctor_schedules (tenant_id, hospital_id, room_id, day_of_week)
    WHERE room_id IS NOT NULL AND status = 'ACTIVE';

ALTER TABLE appointments ADD COLUMN IF NOT EXISTS room_id UUID;
ALTER TABLE appointments ADD COLUMN IF NOT EXISTS location_label VARCHAR(600);

-- Existing appointments show the location text their session had (no room record existed before).
UPDATE appointments a SET location_label = s.location
FROM doctor_schedules s
WHERE a.schedule_id = s.id AND a.location_label IS NULL AND s.location IS NOT NULL;
