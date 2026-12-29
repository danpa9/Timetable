-- Each account counts once a day. daily_visitor only keeps the current day to avoid counting twice.
USE jsp_timetable;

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
