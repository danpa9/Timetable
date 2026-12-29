-- Store double majors and minors separately from the primary affiliation in student.
USE jsp_timetable;

CREATE TABLE IF NOT EXISTS student_additional_major (
    student_id VARCHAR(20) NOT NULL,
    major_type ENUM('DOUBLE','MINOR') NOT NULL,
    college VARCHAR(120) NOT NULL,
    department_name VARCHAR(120) NOT NULL,
    major VARCHAR(120) NOT NULL DEFAULT '',
    PRIMARY KEY (student_id, college, department_name, major),
    FOREIGN KEY (student_id) REFERENCES student (student_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
