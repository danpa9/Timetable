-- Existing selections remain in place when overlap protection is enabled.
USE jsp_timetable;

SET @overlap_migration = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE timetable ADD COLUMN allow_overlap BOOLEAN NOT NULL DEFAULT FALSE',
        'SELECT 1')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'timetable' AND COLUMN_NAME = 'allow_overlap'
);
PREPARE add_timetable_overlap FROM @overlap_migration;
EXECUTE add_timetable_overlap;
DEALLOCATE PREPARE add_timetable_overlap;
