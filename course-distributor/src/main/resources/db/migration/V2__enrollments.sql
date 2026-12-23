ALTER TABLE course ADD COLUMN capacity INTEGER NOT NULL DEFAULT 100;
ALTER TABLE course ADD COLUMN enrolled_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE course ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
CREATE TABLE enrollment (
  id BIGSERIAL PRIMARY KEY,
  student_id BIGINT NOT NULL REFERENCES users(id),
  course_id BIGINT NOT NULL REFERENCES course(id),
  enrolled_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  status VARCHAR(20) NOT NULL CHECK (status IN ('ACTIVE','CANCELLED')),
  CONSTRAINT uq_enrollment_student_course UNIQUE(student_id,course_id)
);
CREATE INDEX idx_enrollment_course_status ON enrollment(course_id,status);
CREATE INDEX idx_course_author ON course(author_id);
CREATE INDEX idx_course_name_lower ON course(lower(name));
INSERT INTO enrollment(student_id,course_id,status)
SELECT DISTINCT student_id,course_id,'ACTIVE' FROM course_students
ON CONFLICT (student_id,course_id) DO NOTHING;
UPDATE course SET enrolled_count = (SELECT count(*) FROM enrollment WHERE enrollment.course_id=course.id AND status='ACTIVE');
UPDATE course SET capacity = enrolled_count WHERE capacity < enrolled_count;
ALTER TABLE course ADD CONSTRAINT chk_course_capacity CHECK (capacity >= 0 AND enrolled_count >= 0 AND enrolled_count <= capacity);
