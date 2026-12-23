package course.course_distributor.config;

import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import course.course_distributor.entity.Course;
import course.course_distributor.entity.Role;
import course.course_distributor.entity.User;
import course.course_distributor.repository.CourseRepository;
import course.course_distributor.repository.RoleRepository;
import course.course_distributor.repository.UserRepository;
import course.course_distributor.service.EnrollmentService;

@Component
@ConditionalOnProperty(name = "app.demo-seed.enabled", havingValue = "true")
public class DemoSeeder implements CommandLineRunner {
    private final UserRepository users;
    private final CourseRepository courses;
    private final RoleRepository roles;
    private final PasswordEncoder passwords;
    private final TransactionTemplate transactions;
    private final EnrollmentService enrollmentService;
    @Value("${app.demo-seed.password:}") private String demoPassword;

    public DemoSeeder(UserRepository users, CourseRepository courses, RoleRepository roles, PasswordEncoder passwords,
            TransactionTemplate transactions, EnrollmentService enrollmentService) {
        this.users=users; this.courses=courses; this.roles=roles; this.passwords=passwords;
        this.transactions=transactions; this.enrollmentService=enrollmentService;
    }
    @Override public void run(String... args) {
        if (demoPassword.length() < 12) throw new IllegalStateException("DEMO_PASSWORD must be at least 12 characters when demo seeding is enabled");
        Long studentId = transactions.execute(status -> {
            Role role = roles.findByName("USER");
            if (role == null) role = roles.save(new Role(null,"USER"));
            User instructor = user("demo_instructor",role);
            User student = user("demo_student",role);
            user("demo_student_2",role);
            user("demo_student_3",role);
            course("Demo: Last Seat", "Single seat concurrency demonstration",1,instructor);
            course("Demo: Java Backend", "General backend course",20,instructor);
            return student.getId();
        });
        // The second course contains sample history; the one-seat course stays empty for concurrency demos.
        Long generalCourseId = courses.findByName("Demo: Java Backend").orElseThrow().getId();
        try { enrollmentService.enroll(generalCourseId, studentId); }
        catch (course.course_distributor.exception.ApiException ex) {
            if (!"Already enrolled".equals(ex.getMessage())) throw ex;
        }
    }
    private User user(String name, Role role) {
        return users.findByUsername(name).orElseGet(() -> users.save(User.builder()
            .username(name).email(name + "@example.test").password(passwords.encode(demoPassword)).roles(Set.of(role)).build()));
    }
    private Course course(String name, String summary, int capacity, User instructor) {
        return courses.findByName(name).orElseGet(() -> courses.save(Course.builder()
            .name(name).shortDescription(summary).description(summary).capacity(capacity).author(instructor).build()));
    }
}
