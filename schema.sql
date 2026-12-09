-- Create/select your own MySQL database before running this script.

CREATE TABLE IF NOT EXISTS ff_users (username VARCHAR(40) PRIMARY KEY, salt VARCHAR(100) NOT NULL, password_hash VARCHAR(100) NOT NULL);

CREATE TABLE IF NOT EXISTS ff_state (username VARCHAR(40) PRIMARY KEY, payload LONGBLOB NOT NULL, FOREIGN KEY(username) REFERENCES ff_users(username));

CREATE TABLE IF NOT EXISTS ff_goals (id VARCHAR(36) PRIMARY KEY, username VARCHAR(40) NOT NULL, title TEXT NOT NULL, motivation TEXT, deadline DATE NOT NULL, priority INT NOT NULL, difficulty VARCHAR(30), FOREIGN KEY(username) REFERENCES ff_users(username));

CREATE TABLE IF NOT EXISTS ff_tasks (id VARCHAR(36) PRIMARY KEY, username VARCHAR(40) NOT NULL, goal_id VARCHAR(36) NOT NULL, title TEXT NOT NULL, estimate INT, spent INT, done BOOLEAN, completed DATE, FOREIGN KEY(goal_id) REFERENCES ff_goals(id), FOREIGN KEY(username) REFERENCES ff_users(username));

CREATE TABLE IF NOT EXISTS ff_schedules (id VARCHAR(36) PRIMARY KEY, username VARCHAR(40) NOT NULL, task_id VARCHAR(36) NOT NULL, study_date DATE, start_time TIME, minutes INT, FOREIGN KEY(task_id) REFERENCES ff_tasks(id), FOREIGN KEY(username) REFERENCES ff_users(username));

CREATE TABLE IF NOT EXISTS ff_time_logs (id BIGINT AUTO_INCREMENT PRIMARY KEY, username VARCHAR(40) NOT NULL, task_id VARCHAR(36) NOT NULL, study_date DATE, minutes INT, FOREIGN KEY(task_id) REFERENCES ff_tasks(id), FOREIGN KEY(username) REFERENCES ff_users(username));

CREATE TABLE IF NOT EXISTS ff_reflections (username VARCHAR(40) NOT NULL, study_date DATE NOT NULL, mood VARCHAR(30), energy INT, regret INT, screen_minutes INT, reason TEXT, note TEXT, PRIMARY KEY(username,study_date), FOREIGN KEY(username) REFERENCES ff_users(username));

CREATE TABLE IF NOT EXISTS ff_reminders (id VARCHAR(36) PRIMARY KEY, username VARCHAR(40) NOT NULL, message TEXT, due_at DATETIME, fired BOOLEAN, FOREIGN KEY(username) REFERENCES ff_users(username));
