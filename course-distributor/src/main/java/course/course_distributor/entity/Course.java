package course.course_distributor.entity;

import java.util.Set;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.FetchType;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Course{

    @Id
    @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 90)
    private String name;

    @Column(nullable = false, length = 150)
    private String shortDescription;

    @Column(length = 1000)
    private String description;

    private String thumbnailUrl;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id")
    private User author;

    @ManyToMany
    @JoinTable(
        name="course_students",
        joinColumns=@JoinColumn(name = "course_id"),
        inverseJoinColumns=@JoinColumn(name = "student_id")
    )
    private Set<User> students;

    @ManyToMany(mappedBy="likedCourses")
    private Set<User> likes;

    @Column(nullable = false)
    @Builder.Default
    private int capacity = 100;

    @Column(nullable = false)
    @Builder.Default
    private int enrolledCount = 0;

    @Version
    private long version;

}
