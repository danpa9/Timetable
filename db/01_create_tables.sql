-- MySQL 8.0 initial schema for the current-term timetable application.
CREATE DATABASE IF NOT EXISTS jsp_timetable
    CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

USE jsp_timetable;

CREATE TABLE IF NOT EXISTS student (
    student_id VARCHAR(20) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    name VARCHAR(40) NOT NULL,
    grade SMALLINT NOT NULL,
    major VARCHAR(120) NOT NULL,
    role ENUM('STUDENT','ADMIN') NOT NULL DEFAULT 'STUDENT',
    mentoring_count INT UNSIGNED DEFAULT NULL,
    college VARCHAR(120) NULL,
    department_name VARCHAR(120) NULL,
    PRIMARY KEY (student_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Store offering departments across terms. An empty major represents a department without a separate major.
CREATE TABLE IF NOT EXISTS department (
    college VARCHAR(120) NOT NULL,
    department_name VARCHAR(120) NOT NULL,
    major VARCHAR(120) NOT NULL DEFAULT '',
    PRIMARY KEY (college, department_name, major)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS student_additional_major (
    student_id VARCHAR(20) NOT NULL,
    major_type ENUM('DOUBLE','MINOR') NOT NULL,
    college VARCHAR(120) NOT NULL,
    department_name VARCHAR(120) NOT NULL,
    major VARCHAR(120) NOT NULL DEFAULT '',
    PRIMARY KEY (student_id, college, department_name, major),
    FOREIGN KEY (student_id) REFERENCES student (student_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS course_section (
    course_code VARCHAR(32) NOT NULL,
    section_no VARCHAR(16) NOT NULL,
    course_name VARCHAR(120) NOT NULL,
    professor VARCHAR(80),
    credits DECIMAL(4,1),
    is_offered BOOLEAN NOT NULL,
    target_year SMALLINT,
    category VARCHAR(30),
    teaching_flag VARCHAR(30) NULL,
    offering_college VARCHAR(120) NULL,
    offering_department VARCHAR(120) NULL,
    offering_major VARCHAR(120) NULL,
    grade_evaluation VARCHAR(60) NULL,
    pass_flag VARCHAR(30) NULL,
    lecture_type VARCHAR(60) NULL,
    delivery_type VARCHAR(60) NULL,
    audience_type VARCHAR(60) NULL,
    area VARCHAR(120) NULL,
    subarea VARCHAR(120) NULL,
    detail_area VARCHAR(120) NULL,
    remarks TEXT NULL,
    team_teaching_flag VARCHAR(30) NULL,
    core_competency TEXT NULL,
    syllabus_flag VARCHAR(30) NULL,
    source_credits VARCHAR(120) NULL,
    source_offered VARCHAR(120) NULL,
    source_canceled VARCHAR(120) NULL,
    source_timetable TEXT NULL,
    source_target_year VARCHAR(120) NULL,
    theory_hours VARCHAR(30) NULL,
    practice_hours VARCHAR(30) NULL,
    professor_affiliation VARCHAR(120) NULL,
    course_type VARCHAR(120) NULL,
    module_flag VARCHAR(30) NULL,
    lecture_evaluation_flag VARCHAR(30) NULL,
    course_preview VARCHAR(120) NULL,
    enrollment_limit VARCHAR(30) NULL,
    PRIMARY KEY (course_code, section_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS class_time (
    course_code VARCHAR(32) NOT NULL,
    section_no VARCHAR(16) NOT NULL,
    weekday SMALLINT NOT NULL,
    period_code VARCHAR(10) NOT NULL,
    classroom VARCHAR(120),
    PRIMARY KEY (course_code, section_no, weekday, period_code),
    FOREIGN KEY (course_code, section_no)
        REFERENCES course_section (course_code, section_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS completed_course (
    student_id VARCHAR(20) NOT NULL,
    course_code VARCHAR(32) NOT NULL,
    PRIMARY KEY (student_id, course_code),
    FOREIGN KEY (student_id) REFERENCES student (student_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS timetable (
    timetable_id BIGINT NOT NULL AUTO_INCREMENT,
    student_id VARCHAR(20) NOT NULL,
    name VARCHAR(40) NOT NULL,
    allow_overlap BOOLEAN NOT NULL DEFAULT FALSE,
    memo VARCHAR(1000) NOT NULL DEFAULT '',
    PRIMARY KEY (timetable_id),
    FOREIGN KEY (student_id) REFERENCES student (student_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS timetable_item (
    timetable_id BIGINT NOT NULL,
    course_code VARCHAR(32) NOT NULL,
    section_no VARCHAR(16) NOT NULL,
    color_index TINYINT UNSIGNED NULL CHECK (color_index BETWEEN 1 AND 10),
    PRIMARY KEY (timetable_id, course_code),
    FOREIGN KEY (timetable_id) REFERENCES timetable (timetable_id),
    FOREIGN KEY (course_code, section_no)
        REFERENCES course_section (course_code, section_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS timetable_event (
    timetable_id BIGINT NOT NULL,
    event_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    name VARCHAR(120) NOT NULL,
    classroom VARCHAR(120),
    professor VARCHAR(80),
    credits DECIMAL(4,1) NOT NULL DEFAULT 0,
    color_index TINYINT UNSIGNED NULL CHECK (color_index BETWEEN 1 AND 10),
    PRIMARY KEY (timetable_id, event_id),
    CONSTRAINT fk_timetable_event_timetable FOREIGN KEY (timetable_id)
        REFERENCES timetable (timetable_id) ON DELETE CASCADE,
    CONSTRAINT ck_timetable_event_credits CHECK (credits >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS timetable_event_time (
    timetable_id BIGINT NOT NULL,
    event_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    weekday SMALLINT NOT NULL,
    start_period SMALLINT NOT NULL,
    end_period SMALLINT NOT NULL,
    PRIMARY KEY (timetable_id, event_id, weekday, start_period),
    CONSTRAINT fk_timetable_event_time_event FOREIGN KEY (timetable_id, event_id)
        REFERENCES timetable_event (timetable_id, event_id) ON DELETE CASCADE,
    CONSTRAINT ck_timetable_event_time_weekday CHECK (weekday BETWEEN 1 AND 7),
    CONSTRAINT ck_timetable_event_time_periods CHECK (start_period BETWEEN 1 AND 20 AND end_period BETWEEN start_period AND 20)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS student_request (
    request_id BIGINT NOT NULL AUTO_INCREMENT,
    student_id VARCHAR(20) NOT NULL,
    title VARCHAR(80) NOT NULL,
    body VARCHAR(2000) NOT NULL,
    status ENUM('RECEIVED','IN_PROGRESS','DONE') NOT NULL DEFAULT 'RECEIVED',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status_changed_at TIMESTAMP NULL,
    PRIMARY KEY (request_id),
    KEY ix_student_request_student (student_id, request_id),
    FOREIGN KEY (student_id) REFERENCES student (student_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS visit_total (
    total_id TINYINT NOT NULL,
    visits BIGINT NOT NULL,
    PRIMARY KEY (total_id)
) ENGINE=InnoDB;

INSERT IGNORE INTO visit_total(total_id,visits) VALUES(1,0);

CREATE TABLE IF NOT EXISTS daily_visitor (
    visit_date DATE NOT NULL,
    student_id VARCHAR(20) NOT NULL,
    PRIMARY KEY (visit_date, student_id),
    FOREIGN KEY (student_id) REFERENCES student (student_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

SHOW TABLES;
