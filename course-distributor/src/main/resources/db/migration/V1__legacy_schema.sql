CREATE TABLE users (id BIGSERIAL PRIMARY KEY, first_name VARCHAR(20), last_name VARCHAR(20), username VARCHAR(40) UNIQUE, email VARCHAR(30) NOT NULL UNIQUE, password VARCHAR(200) NOT NULL, about VARCHAR(300), profile_picture_url VARCHAR(255));
CREATE TABLE role (id BIGSERIAL PRIMARY KEY, name VARCHAR(255));
CREATE TABLE course (id BIGSERIAL PRIMARY KEY, name VARCHAR(90) NOT NULL UNIQUE, short_description VARCHAR(150) NOT NULL, description VARCHAR(1000), thumbnail_url VARCHAR(255), author_id BIGINT REFERENCES users(id));
CREATE TABLE user_roles (user_id BIGINT NOT NULL REFERENCES users(id), role_id BIGINT NOT NULL REFERENCES role(id), PRIMARY KEY (user_id,role_id));
CREATE TABLE course_students (course_id BIGINT NOT NULL REFERENCES course(id), student_id BIGINT NOT NULL REFERENCES users(id), PRIMARY KEY(course_id,student_id));
CREATE TABLE course_like (user_id BIGINT NOT NULL REFERENCES users(id), course_id BIGINT NOT NULL REFERENCES course(id), PRIMARY KEY(user_id,course_id));
CREATE TABLE follow_table (follower_id BIGINT NOT NULL REFERENCES users(id), following_id BIGINT NOT NULL REFERENCES users(id), PRIMARY KEY(follower_id,following_id));
INSERT INTO role(name) VALUES ('USER'),('ADMIN');
