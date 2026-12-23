package course.course_distributor.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import course.course_distributor.security.CustomUserDetails;
import course.course_distributor.exception.ApiException;
import org.springframework.http.HttpStatus;

import course.course_distributor.service.LikeService;

@RestController
@RequestMapping("/like")
public class LikeController {
    
    @Autowired
    private LikeService service;

    @PostMapping("/{userId}/{courseId}")
    public ResponseEntity<String> likeCourse(@PathVariable Long userId, @PathVariable Long courseId, @AuthenticationPrincipal CustomUserDetails principal){
        if (!principal.getUser().getId().equals(userId)) throw new ApiException(HttpStatus.FORBIDDEN, "Cannot like for another user");
        service.likeCourse(userId, courseId);
        return ResponseEntity.status(200).body("User with ID " + userId + " liked Course with ID " + courseId);
    }

    @PostMapping("/{courseId}")
    public ResponseEntity<Void> likeCourseAsSelf(@PathVariable Long courseId, @AuthenticationPrincipal CustomUserDetails principal) {
        service.likeCourse(principal.getUser().getId(), courseId);
        return ResponseEntity.noContent().build();
    }

}
