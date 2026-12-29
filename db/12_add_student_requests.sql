-- Requests are visible to their author and administrators.
USE jsp_timetable;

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
