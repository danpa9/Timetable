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
    PRIMARY KEY (student_id)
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
    PRIMARY KEY (timetable_id),
    FOREIGN KEY (student_id) REFERENCES student (student_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS timetable_item (
    timetable_id BIGINT NOT NULL,
    course_code VARCHAR(32) NOT NULL,
    section_no VARCHAR(16) NOT NULL,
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

SHOW TABLES;
