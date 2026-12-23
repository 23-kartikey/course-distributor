package course.course_distributor.dto;

import java.time.Instant;
import course.course_distributor.entity.Enrollment;

public record EnrollmentResponse(Long id, Long courseId, Long studentId, Instant enrolledAt, Enrollment.Status status) {
    public static EnrollmentResponse from(Enrollment enrollment) {
        return new EnrollmentResponse(enrollment.getId(), enrollment.getCourse().getId(), enrollment.getStudent().getId(), enrollment.getEnrolledAt(), enrollment.getStatus());
    }
}
