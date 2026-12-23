package course.course_distributor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.support.TransactionTemplate;
import course.course_distributor.entity.Course;
import course.course_distributor.entity.Enrollment;
import course.course_distributor.entity.User;
import course.course_distributor.exception.ApiException;
import course.course_distributor.repository.CourseRepository;
import course.course_distributor.repository.EnrollmentRepository;
import course.course_distributor.repository.UserRepository;
import course.course_distributor.service.CourseCache;
import course.course_distributor.service.EnrollmentService;
import jakarta.persistence.EntityManager;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

class EnrollmentServiceTest {
    TransactionTemplate transactions = mock(TransactionTemplate.class);
    CourseRepository courses = mock(CourseRepository.class);
    UserRepository users = mock(UserRepository.class);
    EnrollmentRepository enrollments = mock(EnrollmentRepository.class);
    EntityManager entityManager = mock(EntityManager.class);
    CourseCache cache = mock(CourseCache.class);
    SimpleMeterRegistry metrics = new SimpleMeterRegistry();
    EnrollmentService service;
    Course course;
    User user;

    @BeforeEach void setup() {
        service = new EnrollmentService(transactions,courses,users,enrollments,entityManager,metrics,cache);
        when(transactions.execute(any())).thenAnswer(call -> ((org.springframework.transaction.support.TransactionCallback<?>)call.getArgument(0)).doInTransaction(null));
        user = new User(); user.setId(1L);
        course = new Course(); course.setId(2L); course.setCapacity(1);
        when(users.findById(1L)).thenReturn(Optional.of(user));
        when(courses.findById(2L)).thenReturn(Optional.of(course));
        when(enrollments.findByStudentIdAndCourseId(1L,2L)).thenReturn(Optional.empty());
    }

    @Test void enrollsAndCountsSeat() {
        assertEquals(Enrollment.Status.ACTIVE, service.enroll(2L,1L).status());
        assertEquals(1, course.getEnrolledCount());
        verify(entityManager).flush();
        verify(cache).invalidateCourse(2L);
    }
    @Test void rejectsDuplicate() {
        Enrollment existing = new Enrollment(); existing.setStatus(Enrollment.Status.ACTIVE);
        when(enrollments.findByStudentIdAndCourseId(1L,2L)).thenReturn(Optional.of(existing));
        assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> service.enroll(2L,1L)).getStatus());
        assertEquals(0,course.getEnrolledCount());
    }
    @Test void rejectsFullCourse() {
        course.setEnrolledCount(1);
        assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> service.enroll(2L,1L)).getStatus());
    }
    @Test void rejectsMissingStudent() {
        when(users.findById(1L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> service.enroll(2L,1L)).getStatus());
    }
    @Test void rejectsMissingCourse() {
        when(courses.findById(2L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> service.enroll(2L,1L)).getStatus());
    }
    @Test void retriesConflict() {
        doAnswer(call -> { course.setEnrolledCount(0); throw new ObjectOptimisticLockingFailureException(Course.class,2L); }).doNothing().when(entityManager).flush();
        service.enroll(2L,1L);
        verify(transactions,times(2)).execute(any());
        assertEquals(1,metrics.get("enrollment.retry").counter().count());
    }
    @Test void cancellationReleasesSeat() {
        Enrollment existing = new Enrollment(); existing.setId(9L); existing.setStatus(Enrollment.Status.ACTIVE);
        existing.setStudent(user); existing.setCourse(course);
        course.setEnrolledCount(1);
        when(enrollments.findByStudentIdAndCourseId(1L,2L)).thenReturn(Optional.of(existing));
        assertEquals(Enrollment.Status.CANCELLED, service.cancel(2L,1L).status());
        assertEquals(0,course.getEnrolledCount());
        verify(cache).invalidateCourse(2L);
    }
    @Test void repeatedCancellationDoesNotDecrementAgain() {
        Enrollment existing = new Enrollment(); existing.setId(9L); existing.setStatus(Enrollment.Status.CANCELLED);
        existing.setStudent(user); existing.setCourse(course);
        when(enrollments.findByStudentIdAndCourseId(1L,2L)).thenReturn(Optional.of(existing));
        service.cancel(2L,1L);
        assertEquals(0,course.getEnrolledCount());
        verify(entityManager,never()).flush();
    }
}
