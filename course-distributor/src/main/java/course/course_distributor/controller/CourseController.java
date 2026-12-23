package course.course_distributor.controller;


import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import course.course_distributor.dto.CourseResponse;
import course.course_distributor.dto.UpdateCourseRequest;
import jakarta.validation.Valid;
import course.course_distributor.security.CustomUserDetails;
import course.course_distributor.service.CourseService;

@RestController
@RequestMapping("/courses")
public class CourseController {

    private static final Logger logger = LoggerFactory.getLogger(CourseController.class);

    @Autowired
    private CourseService service;

    @PostMapping("/new")
    public ResponseEntity<CourseResponse> newCourse(@RequestParam String name, 
                                                    @RequestParam String shortDescription, 
                                                    @RequestParam String description, 
                                                    @RequestParam(required = false) MultipartFile thumbnail,
                                                    @RequestParam(defaultValue = "100") int capacity,
                                    @AuthenticationPrincipal CustomUserDetails userDetails) throws IOException{
        logger.info("=============REQUEST INSIDE CONTROLLER=============");
        return ResponseEntity.status(201).body(service.newCourse(name, shortDescription, description, thumbnail, userDetails.getUser(), capacity));
    }
    @PutMapping("/{id}")
    public CourseResponse updateCourse(@PathVariable Long id, @Valid @RequestBody UpdateCourseRequest request,
            @AuthenticationPrincipal CustomUserDetails principal) {
        return service.updateCourse(id, request, principal.getUser().getId());
    }
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteCourse(@PathVariable Long id, @AuthenticationPrincipal CustomUserDetails principal) {
        service.deleteCourse(id, principal.getUser().getId());
        return ResponseEntity.noContent().build();
    }
    
}
