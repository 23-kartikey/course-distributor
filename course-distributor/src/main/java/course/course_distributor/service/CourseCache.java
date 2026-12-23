package course.course_distributor.service;

import java.time.Duration;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import com.fasterxml.jackson.databind.ObjectMapper;
import course.course_distributor.dto.CourseResponse;
import io.micrometer.core.instrument.MeterRegistry;

@Component
public class CourseCache {
    private final StringRedisTemplate redis;
    private final ObjectMapper json = new ObjectMapper();
    private final Duration ttl;
    private final MeterRegistry metrics;
    public CourseCache(StringRedisTemplate redis, @Value("${app.cache-ttl:PT30S}") Duration ttl, MeterRegistry metrics) {
        this.redis = redis; this.ttl = ttl; this.metrics = metrics;
    }
    private String key(Long id) { return "course:v1:" + id; }
    public Optional<CourseResponse> get(Long id) {
        try {
            String value = redis.opsForValue().get(key(id));
            if (value == null) { metrics.counter("course.cache.miss").increment(); return Optional.empty(); }
            metrics.counter("course.cache.hit").increment();
            return Optional.of(json.readValue(value, CourseResponse.class));
        } catch (Exception ex) {
            metrics.counter("course.cache.failure").increment();
            return Optional.empty();
        }
    }
    public void put(CourseResponse course) {
        try { redis.opsForValue().set(key(course.id()), json.writeValueAsString(course), ttl); }
        catch (Exception ex) { metrics.counter("course.cache.failure").increment(); }
    }
    public void invalidateCourse(Long id) {
        try { redis.delete(key(id)); }
        catch (Exception ex) { metrics.counter("course.cache.failure").increment(); }
    }
}
