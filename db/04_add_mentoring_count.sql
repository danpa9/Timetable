-- NULL marks students whose mentoring count has not been read from a workbook yet.
USE jsp_timetable;

SET @mentoring_migration = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE student ADD COLUMN mentoring_count INT UNSIGNED DEFAULT NULL',
        'SELECT 1')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'student' AND COLUMN_NAME = 'mentoring_count'
);
PREPARE add_mentoring_count FROM @mentoring_migration;
EXECUTE add_mentoring_count;
DEALLOCATE PREPARE add_mentoring_count;
