-- Run once for an older database whose student table has no role column.
USE jsp_timetable;
ALTER TABLE student ADD COLUMN role ENUM('STUDENT','ADMIN') NOT NULL DEFAULT 'STUDENT';
