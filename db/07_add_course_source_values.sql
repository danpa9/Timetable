-- Keep the original Excel text independently of the typed timetable fields.
USE jsp_timetable;

SET @original_group_concat_max_len = @@SESSION.group_concat_max_len;
SET SESSION group_concat_max_len = 4096;

WITH additions AS (
    SELECT 'source_credits' AS column_name, 'VARCHAR(120) NULL' AS definition
    UNION ALL SELECT 'source_offered', 'VARCHAR(120) NULL'
    UNION ALL SELECT 'source_canceled', 'VARCHAR(120) NULL'
    UNION ALL SELECT 'source_timetable', 'TEXT NULL'
    UNION ALL SELECT 'source_target_year', 'VARCHAR(120) NULL'
)
SELECT CONCAT('ALTER TABLE course_section ',
              GROUP_CONCAT(CONCAT('ADD COLUMN ', a.column_name, ' ', a.definition)
                           ORDER BY a.column_name SEPARATOR ', '))
INTO @course_source_migration
FROM additions a
LEFT JOIN information_schema.COLUMNS c
    ON c.TABLE_SCHEMA = DATABASE() AND c.TABLE_NAME = 'course_section' AND c.COLUMN_NAME = a.column_name
WHERE c.COLUMN_NAME IS NULL;

SET SESSION group_concat_max_len = CAST(@original_group_concat_max_len AS UNSIGNED);

SET @course_source_migration = COALESCE(@course_source_migration, 'DO 0');
PREPARE add_course_source FROM @course_source_migration;
EXECUTE add_course_source;
DEALLOCATE PREPARE add_course_source;
