import API from "./api";
import type { Course } from "../types/course";
import type { PageResponse } from "../types/types";

export const getCourses = async (page: number, search = ""):Promise<PageResponse<Course>> => {

    const response = await API.get("public/courses",
        {
            params: {
                page, size: 6, search
            }
        }
    );
    return response.data;
}

export const enroll = async (courseId: number) => API.post(`/courses/${courseId}/enrollments`);
export const cancelEnrollment = async (courseId: number) => API.delete(`/courses/${courseId}/enrollments/me`);
export const likeCourse = async (courseId: number) => API.post(`/like/${courseId}`);

export const postCourse = async( formData: FormData ):Promise<Course> => {
    
    const response = await API.post(
        "courses/new",
        formData,
        {
            headers: {
                "Content-Type":
                    "multipart/form-data"
            }
        }
    )

    return response.data;

}
