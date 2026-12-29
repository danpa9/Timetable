-- Each timetable keeps one free-form memo. Existing timetables start with an empty memo.
USE jsp_timetable;

SET @memo_migration = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE timetable ADD COLUMN memo VARCHAR(1000) NOT NULL DEFAULT \'\'',
        'DO 0')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'timetable' AND COLUMN_NAME = 'memo'
);
PREPARE add_timetable_memo FROM @memo_migration;
EXECUTE add_timetable_memo;
DEALLOCATE PREPARE add_timetable_memo;
