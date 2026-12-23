import { useState, useEffect } from "react";
import type {Course} from "../types/course";
import CourseCard from "../components/CourseCard";
import { getCourses } from "../services/CourseService";
import "../styles/Courses.css";

const Courses = () =>{
    
    const [courses, setCourses] = useState<Course[]>([]);
    const [search, setSearch] = useState("");
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState("");
    const [page, setPage] = useState(0);
    const [totalPages, setTotalPages] = useState(0);

    useEffect(() => {

        const fetchCourses= async() => {
            try{
                setLoading(true);
                const response = await getCourses(page, search);
                setCourses(response.content);
                setTotalPages(response.totalPages);
            }
            catch{
                setError("Unable to load courses");
            }
            finally { setLoading(false); }
        }

        fetchCourses();


    }, [page, search])

    return(
        <div className="courses-page">
            <input aria-label="Search courses" placeholder="Search courses" value={search} onChange={e => {setPage(0); setSearch(e.target.value)}} />
            {loading && <p>Loading courses...</p>}
            {error && <p role="alert">{error}</p>}
            <div className = "course-grid">
                {
                    courses.map(course => (

                        <CourseCard key={course.id} course={course} />

                    ))
                }
            </div>

            <div className = "pagination">

                <button
                    disabled={page === 0}
                    onClick={()=>
                        setPage(page-1)
                    }
                >
                    Prev
                </button>

                <span>Page {page + 1}</span> 

                <button
                    disabled={
                        page >= totalPages - 1
                    }

                    onClick = {()=>
                        setPage(page+1)
                    }
                >
                    Next
                </button>

            </div>
        </div>
    );

}

export default Courses;
