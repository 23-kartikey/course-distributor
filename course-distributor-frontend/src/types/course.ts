export type Course = {
    id: number,
    name: string,
    shortDescription: string,
    thumbnailUrl?: string,
    authorId: number
    capacity?: number,
    enrolledCount?: number
};



export type CourseForm = {
    name: string,
    shortDescription: string,
    description: string,
    thumbnail: File
}
