import "../styles/Courses.css";

import type { Course } from "../types/course";
import { useState } from "react";
import { enroll, cancelEnrollment, likeCourse } from "../services/CourseService";

type CourseCardProps = {
    course: Course    
}

const CourseCard = ({course}:CourseCardProps) => {
    const [enrolled, setEnrolled] = useState(false);
    const [count, setCount] = useState(course.enrolledCount ?? 0);
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState("");
    const changeEnrollment = async () => {
        setBusy(true); setError("");
        try {
            if (enrolled) { await cancelEnrollment(course.id); setCount(Math.max(0,count - 1)); }
            else { await enroll(course.id); setCount(count + 1); }
            setEnrolled(!enrolled);
        } catch { setError("Enrollment request failed. Sign in or refresh availability."); }
        finally { setBusy(false); }
    };
    return(
        <div className = "course-card">
            <div className="course-banner">

                <img
                    src={`${(import.meta.env.VITE_API_URL || "http://localhost:8080/").replace(/\/$/, "")}${course.thumbnailUrl || ""}`}

                    alt={course.name}

                    className="banner-image"
                    
                />
                <div className="banner-overlay" />

                <h2>{course.name}</h2>
            </div>
            <div className = "course-content">
                <p>{course.shortDescription}</p>
                <p>{count} / {course.capacity ?? 100} seats filled</p>
                <button disabled={busy || (!enrolled && count >= (course.capacity ?? 100))} onClick={changeEnrollment}>{enrolled ? "Cancel enrollment" : "Enroll"}</button>
                <button disabled={busy} onClick={() => likeCourse(course.id).catch(() => setError("Could not like course"))}>Like</button>
                {error && <p role="alert">{error}</p>}
            </div>
            <div className = "author-container">
                <p><a className="author" href = {`/profile/${course.authorId}`}>Author</a></p>
            </div>
        </div>
    )
}

export default CourseCard;
