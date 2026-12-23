package course.course_distributor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;
import course.course_distributor.dto.UpdateCourseRequest;
import course.course_distributor.entity.Course;
import course.course_distributor.entity.User;
import course.course_distributor.exception.ApiException;
import course.course_distributor.repository.CourseRepository;
import course.course_distributor.service.CourseCache;
import course.course_distributor.service.CourseService;
import jakarta.persistence.EntityManager;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

class CourseSecurityAndCacheTest {
    @Test void onlyAuthorCanUpdateCourse() {
        CourseService service = new CourseService();
        CourseRepository repository = mock(CourseRepository.class);
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        EntityManager entityManager = mock(EntityManager.class);
        ReflectionTestUtils.setField(service,"courseRepo",repository);
        ReflectionTestUtils.setField(service,"transactions",transactions);
        ReflectionTestUtils.setField(service,"entityManager",entityManager);
        when(transactions.execute(any())).thenAnswer(call -> ((org.springframework.transaction.support.TransactionCallback<?>)call.getArgument(0)).doInTransaction(null));
        User author = new User(); author.setId(1L);
        Course course = new Course(); course.setId(2L); course.setAuthor(author);
        when(repository.findById(2L)).thenReturn(Optional.of(course));
        ApiException failure = assertThrows(ApiException.class, () -> service.updateCourse(2L,
            new UpdateCourseRequest("Java", "Course description", "Details", 10), 3L));
        assertEquals(HttpStatus.FORBIDDEN,failure.getStatus());
        verify(entityManager,never()).flush();
    }
    @Test void redisFailureFallsBackToDatabasePath() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenThrow(new IllegalStateException("Redis unavailable"));
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        CourseCache cache = new CourseCache(redis, Duration.ofSeconds(30), meters);
        assertTrue(cache.get(2L).isEmpty());
        assertEquals(1, meters.get("course.cache.failure").counter().count());
    }
}
