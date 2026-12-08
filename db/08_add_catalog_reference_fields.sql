-- Preserve reference values from the catalog workbook.
USE jsp_timetable;

SET @original_group_concat_max_len = @@SESSION.group_concat_max_len;
SET SESSION group_concat_max_len = 4096;

WITH additions AS (
    SELECT 'theory_hours' AS column_name, 'VARCHAR(30) NULL' AS definition
    UNION ALL SELECT 'practice_hours', 'VARCHAR(30) NULL'
    UNION ALL SELECT 'professor_affiliation', 'VARCHAR(120) NULL'
    UNION ALL SELECT 'course_type', 'VARCHAR(120) NULL'
    UNION ALL SELECT 'module_flag', 'VARCHAR(30) NULL'
    UNION ALL SELECT 'lecture_evaluation_flag', 'VARCHAR(30) NULL'
    UNION ALL SELECT 'course_preview', 'VARCHAR(120) NULL'
    UNION ALL SELECT 'enrollment_limit', 'VARCHAR(30) NULL'
)
SELECT CONCAT('ALTER TABLE course_section ',
              GROUP_CONCAT(CONCAT('ADD COLUMN ', a.column_name, ' ', a.definition)
                           ORDER BY a.column_name SEPARATOR ', '))
INTO @catalog_reference_migration
FROM additions a
LEFT JOIN information_schema.COLUMNS c
    ON c.TABLE_SCHEMA = DATABASE() AND c.TABLE_NAME = 'course_section' AND c.COLUMN_NAME = a.column_name
WHERE c.COLUMN_NAME IS NULL;

SET SESSION group_concat_max_len = CAST(@original_group_concat_max_len AS UNSIGNED);

SET @catalog_reference_migration = COALESCE(@catalog_reference_migration, 'DO 0');
PREPARE add_catalog_reference FROM @catalog_reference_migration;
EXECUTE add_catalog_reference;
DEALLOCATE PREPARE add_catalog_reference;
