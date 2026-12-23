package course.course_distributor.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import course.course_distributor.entity.Course;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.Optional;

public interface CourseRepository extends JpaRepository<Course, Long>{
    Page<Course> findByNameContainingIgnoreCase(String name, Pageable pageable);
    Optional<Course> findByName(String name);
}
