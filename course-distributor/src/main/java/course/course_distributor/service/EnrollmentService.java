package course.course_distributor.service;

import java.time.Instant;
import java.util.Optional;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import course.course_distributor.dto.EnrollmentResponse;
import course.course_distributor.entity.Course;
import course.course_distributor.entity.Enrollment;
import course.course_distributor.entity.User;
import course.course_distributor.exception.ApiException;
import course.course_distributor.repository.CourseRepository;
import course.course_distributor.repository.EnrollmentRepository;
import course.course_distributor.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;
import io.micrometer.core.instrument.MeterRegistry;

@Service
public class EnrollmentService {
    private static final int MAX_ATTEMPTS = 16;
    private final TransactionTemplate transactions;
    private final CourseRepository courses;
    private final UserRepository users;
    private final EnrollmentRepository enrollments;
    private final EntityManager entityManager;
    private final MeterRegistry metrics;
    private final CourseCache cache;

    public EnrollmentService(TransactionTemplate transactions, CourseRepository courses, UserRepository users,
            EnrollmentRepository enrollments, EntityManager entityManager, MeterRegistry metrics, CourseCache cache) {
        this.transactions = transactions;
        this.courses = courses;
        this.users = users;
        this.enrollments = enrollments;
        this.entityManager = entityManager;
        this.metrics = metrics;
        this.cache = cache;
    }

    public EnrollmentResponse enroll(Long courseId, Long studentId) {
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            try {
                EnrollmentResponse result = transactions.execute(status -> enrollInTransaction(courseId, studentId));
                cache.invalidateCourse(courseId);
                metrics.counter("enrollment.success").increment();
                return result;
            } catch (OptimisticLockingFailureException | OptimisticLockException ex) {
                metrics.counter("enrollment.optimistic_conflict").increment();
                if (attempt == MAX_ATTEMPTS - 1) throw new ApiException(HttpStatus.CONFLICT, "Course is busy; please retry");
                metrics.counter("enrollment.retry").increment();
            } catch (ApiException ex) {
                metrics.counter("enrollment.rejected").increment();
                throw ex;
            } catch (DataIntegrityViolationException ex) {
                metrics.counter("enrollment.duplicate").increment();
                metrics.counter("enrollment.rejected").increment();
                throw new ApiException(HttpStatus.CONFLICT, "Already enrolled or course constraint violated");
            }
        }
        throw new ApiException(HttpStatus.CONFLICT, "Course is busy; please retry");
    }

    private EnrollmentResponse enrollInTransaction(Long courseId, Long studentId) {
        User student = users.findById(studentId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Student not found"));
        Course course = courses.findById(courseId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Course not found"));
        Optional<Enrollment> existing = enrollments.findByStudentIdAndCourseId(studentId, courseId);
        if (existing.isPresent() && existing.get().getStatus() == Enrollment.Status.ACTIVE) {
            metrics.counter("enrollment.duplicate").increment();
            throw new ApiException(HttpStatus.CONFLICT, "Already enrolled");
        }
        if (course.getEnrolledCount() >= course.getCapacity()) {
            metrics.counter("enrollment.capacity_rejected").increment();
            throw new ApiException(HttpStatus.CONFLICT, "Course is full");
        }
        Enrollment enrollment = existing.orElseGet(Enrollment::new);
        enrollment.setStudent(student);
        enrollment.setCourse(course);
        enrollment.setStatus(Enrollment.Status.ACTIVE);
        enrollment.setEnrolledAt(Instant.now());
        course.setEnrolledCount(course.getEnrolledCount() + 1);
        enrollments.save(enrollment);
        entityManager.flush();
        return EnrollmentResponse.from(enrollment);
    }

    public EnrollmentResponse cancel(Long courseId, Long studentId) {
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            try {
                EnrollmentResponse result = transactions.execute(status -> cancelInTransaction(courseId, studentId));
                cache.invalidateCourse(courseId);
                return result;
            } catch (OptimisticLockingFailureException | OptimisticLockException ex) {
                metrics.counter("enrollment.optimistic_conflict").increment();
                if (attempt == MAX_ATTEMPTS - 1) throw new ApiException(HttpStatus.CONFLICT, "Course is busy; please retry");
                metrics.counter("enrollment.retry").increment();
            }
        }
        throw new ApiException(HttpStatus.CONFLICT, "Course is busy; please retry");
    }

    private EnrollmentResponse cancelInTransaction(Long courseId, Long studentId) {
            Enrollment enrollment = enrollments.findByStudentIdAndCourseId(studentId, courseId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Enrollment not found"));
            if (enrollment.getStatus() == Enrollment.Status.CANCELLED) return EnrollmentResponse.from(enrollment);
            Course course = courses.findById(courseId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Course not found"));
            enrollment.setStatus(Enrollment.Status.CANCELLED);
            course.setEnrolledCount(course.getEnrolledCount() - 1);
            entityManager.flush();
            return EnrollmentResponse.from(enrollment);
    }
}
