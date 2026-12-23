package course.course_distributor.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import course.course_distributor.dto.EnrollmentResponse;
import course.course_distributor.security.CustomUserDetails;
import course.course_distributor.service.EnrollmentService;

@RestController
@RequestMapping("/courses/{courseId}/enrollments")
public class EnrollmentController {
    private final EnrollmentService service;
    public EnrollmentController(EnrollmentService service) { this.service = service; }
    @PostMapping
    public ResponseEntity<EnrollmentResponse> enroll(@PathVariable Long courseId, @AuthenticationPrincipal CustomUserDetails principal) {
        return ResponseEntity.status(201).body(service.enroll(courseId, principal.getUser().getId()));
    }
    @DeleteMapping("/me")
    public EnrollmentResponse cancel(@PathVariable Long courseId, @AuthenticationPrincipal CustomUserDetails principal) {
        return service.cancel(courseId, principal.getUser().getId());
    }
}
