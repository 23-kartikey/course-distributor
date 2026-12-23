DELETE FROM course_like a USING course_like b
WHERE a.ctid < b.ctid AND a.user_id = b.user_id AND a.course_id = b.course_id;
CREATE UNIQUE INDEX IF NOT EXISTS uq_course_like_user_course ON course_like(user_id, course_id);
