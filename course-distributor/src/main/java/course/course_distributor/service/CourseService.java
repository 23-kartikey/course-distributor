package course.course_distributor.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import course.course_distributor.dto.CourseResponse;
import course.course_distributor.dto.UpdateCourseRequest;
import course.course_distributor.entity.Course;
import course.course_distributor.entity.User;
import course.course_distributor.repository.CourseRepository;
import course.course_distributor.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionTemplate;
import jakarta.persistence.EntityManager;

@Service
public class CourseService {

    @Autowired
    private CourseRepository courseRepo;

    @Autowired
    private CourseCache cache;
    @Autowired
    private TransactionTemplate transactions;
    @Autowired
    private EntityManager entityManager;

    public Page<CourseResponse> getCourses(Pageable pageable, String search){
        if (pageable.getPageSize() > 50 || pageable.getPageSize() < 1) throw new ApiException(HttpStatus.BAD_REQUEST, "Page size must be 1-50");
        if (pageable.getSort().stream().anyMatch(order -> !java.util.Set.of("id", "name", "enrolledCount", "capacity").contains(order.getProperty())))
            throw new ApiException(HttpStatus.BAD_REQUEST, "Unsupported sort field");
        return (search == null || search.isBlank() ? courseRepo.findAll(pageable) : courseRepo.findByNameContainingIgnoreCase(search.trim(), pageable)).map(this::toResponse);
    }

    public CourseResponse getCourse(Long id) {
        return cache.get(id).orElseGet(() -> {
            CourseResponse response = toResponse(courseRepo.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Course not found")));
            cache.put(response);
            return response;
        });
    }

    public CourseResponse updateCourse(Long id, UpdateCourseRequest request, Long actorId) {
        CourseResponse result = transactions.execute(status -> {
            Course course = courseRepo.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Course not found"));
            if (course.getAuthor() == null || !course.getAuthor().getId().equals(actorId)) throw new ApiException(HttpStatus.FORBIDDEN, "Only the author may edit this course");
            if (request.capacity() < course.getEnrolledCount()) throw new ApiException(HttpStatus.CONFLICT, "Capacity is below current enrollment");
            course.setName(request.name());
            course.setShortDescription(request.shortDescription());
            course.setDescription(request.description());
            course.setCapacity(request.capacity());
            entityManager.flush();
            return toResponse(course);
        });
        cache.invalidateCourse(id);
        return result;
    }

    public void deleteCourse(Long id, Long actorId) {
        transactions.executeWithoutResult(status -> {
            Course course = courseRepo.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Course not found"));
            if (course.getAuthor() == null || !course.getAuthor().getId().equals(actorId)) throw new ApiException(HttpStatus.FORBIDDEN, "Only the author may delete this course");
            if (course.getEnrolledCount() > 0) throw new ApiException(HttpStatus.CONFLICT, "Cancel enrollments before deleting course");
            courseRepo.delete(course);
            entityManager.flush();
        });
        cache.invalidateCourse(id);
    }

    public CourseResponse newCourse(String name, 
                                    String shortDescription, 
                                    String description, 
                                    MultipartFile thumbnail, 
                                    User user, int capacity) throws IOException{
        if (capacity < 1) throw new ApiException(HttpStatus.BAD_REQUEST, "Capacity must be positive");
        if (name == null || name.isBlank() || name.length() > 90 || shortDescription == null || shortDescription.isBlank() || shortDescription.length() > 150 || (description != null && description.length() > 1000))
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid course fields");
        
        String thumbnailUrl = null;
        if (thumbnail != null && !thumbnail.isEmpty()) {
            String original = thumbnail.getOriginalFilename() == null ? "image" : thumbnail.getOriginalFilename();
            String fileName = UUID.randomUUID() + "_" + Path.of(original).getFileName();
            Path uploadPath = Path.of("uploads");
            Files.createDirectories(uploadPath);
            Files.copy(thumbnail.getInputStream(), uploadPath.resolve(fileName));
            thumbnailUrl = "/uploads/" + fileName;
        }

        Course course = Course.builder()
                                .name(name)
                                .shortDescription(shortDescription)
                                .description(description)
                                .thumbnailUrl(thumbnailUrl)
                                .author(user)
                                .capacity(capacity)
                                .build();
        
        CourseResponse response = toResponse(courseRepo.save(course));
        cache.invalidateCourse(response.id());
        return response;

    }
    
    private CourseResponse toResponse(Course course){
        return CourseResponse
            .builder()
            .id(course.getId())
            .name(course.getName())
            .shortDescription(course.getShortDescription())
            .thumbnailUrl(course.getThumbnailUrl())
            .authorId(course.getAuthor() == null ? null : course.getAuthor().getId())
            .capacity(course.getCapacity())
            .enrolledCount(course.getEnrolledCount())
            .build();
    }

}
