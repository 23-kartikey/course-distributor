package course.course_distributor.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateCourseRequest(
    @NotBlank @Size(max = 90) String name,
    @NotBlank @Size(max = 150) String shortDescription,
    @Size(max = 1000) String description,
    @Min(1) int capacity) {}
