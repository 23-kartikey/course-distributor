package course.course_distributor.repository;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import course.course_distributor.entity.Enrollment;

public interface EnrollmentRepository extends JpaRepository<Enrollment, Long> {
    Optional<Enrollment> findByStudentIdAndCourseId(Long studentId, Long courseId);
    long countByCourseIdAndStatus(Long courseId, Enrollment.Status status);
}
