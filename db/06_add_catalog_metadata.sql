-- Add optional workbook metadata and affiliation fields without rewriting existing rows.
USE jsp_timetable;

-- Store offering departments across terms. An empty major represents a department without a separate major.
CREATE TABLE IF NOT EXISTS department (
    college VARCHAR(120) NOT NULL,
    department_name VARCHAR(120) NOT NULL,
    major VARCHAR(120) NOT NULL DEFAULT '',
    PRIMARY KEY (college, department_name, major)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

SET @original_group_concat_max_len = @@SESSION.group_concat_max_len;
SET SESSION group_concat_max_len = 4096;

-- MySQL 8.0 requires a column existence check before each ADD COLUMN on reruns.
WITH additions AS (
    SELECT 'student' AS table_name, 1 AS sort_order, 'college' AS column_name, 'VARCHAR(120) NULL' AS definition
    UNION ALL SELECT 'student', 2, 'department_name', 'VARCHAR(120) NULL'
    UNION ALL SELECT 'course_section', 1, 'teaching_flag', 'VARCHAR(30) NULL'
    UNION ALL SELECT 'course_section', 2, 'offering_college', 'VARCHAR(120) NULL'
    UNION ALL SELECT 'course_section', 3, 'offering_department', 'VARCHAR(120) NULL'
    UNION ALL SELECT 'course_section', 4, 'offering_major', 'VARCHAR(120) NULL'
    UNION ALL SELECT 'course_section', 5, 'grade_evaluation', 'VARCHAR(60) NULL'
    UNION ALL SELECT 'course_section', 6, 'pass_flag', 'VARCHAR(30) NULL'
    UNION ALL SELECT 'course_section', 7, 'lecture_type', 'VARCHAR(60) NULL'
    UNION ALL SELECT 'course_section', 8, 'delivery_type', 'VARCHAR(60) NULL'
    UNION ALL SELECT 'course_section', 9, 'audience_type', 'VARCHAR(60) NULL'
    UNION ALL SELECT 'course_section', 10, 'area', 'VARCHAR(120) NULL'
    UNION ALL SELECT 'course_section', 11, 'subarea', 'VARCHAR(120) NULL'
    UNION ALL SELECT 'course_section', 12, 'detail_area', 'VARCHAR(120) NULL'
    UNION ALL SELECT 'course_section', 13, 'remarks', 'TEXT NULL'
    UNION ALL SELECT 'course_section', 14, 'team_teaching_flag', 'VARCHAR(30) NULL'
    UNION ALL SELECT 'course_section', 15, 'core_competency', 'TEXT NULL'
    UNION ALL SELECT 'course_section', 16, 'syllabus_flag', 'VARCHAR(30) NULL'
),
missing_columns AS (
    SELECT a.table_name,
           GROUP_CONCAT(CONCAT('ADD COLUMN ', a.column_name, ' ', a.definition)
                        ORDER BY a.sort_order SEPARATOR ', ') AS clauses
    FROM additions a
    LEFT JOIN information_schema.COLUMNS c
        ON c.TABLE_SCHEMA = DATABASE()
        AND c.TABLE_NAME = a.table_name
        AND c.COLUMN_NAME = a.column_name
    WHERE c.COLUMN_NAME IS NULL
    GROUP BY a.table_name
)
SELECT MAX(CASE WHEN table_name = 'student' THEN CONCAT('ALTER TABLE student ', clauses) END),
       MAX(CASE WHEN table_name = 'course_section' THEN CONCAT('ALTER TABLE course_section ', clauses) END)
INTO @student_affiliation_migration, @course_metadata_migration
FROM missing_columns;

SET SESSION group_concat_max_len = CAST(@original_group_concat_max_len AS UNSIGNED);

SET @student_affiliation_migration = COALESCE(@student_affiliation_migration, 'DO 0');
PREPARE add_student_affiliation FROM @student_affiliation_migration;
EXECUTE add_student_affiliation;
DEALLOCATE PREPARE add_student_affiliation;

SET @course_metadata_migration = COALESCE(@course_metadata_migration, 'DO 0');
PREPARE add_course_metadata FROM @course_metadata_migration;
EXECUTE add_course_metadata;
DEALLOCATE PREPARE add_course_metadata;
