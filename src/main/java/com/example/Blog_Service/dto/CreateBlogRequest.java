package com.example.Blog_Service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import com.example.Blog_Service.entity.Blog;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class CreateBlogRequest {
    @NotBlank(message = "Title cannot be empty")
    @Size(max = 200)
    private String title;

    @NotBlank(message = "Content cannot be empty")
    private String content;

    /** PUBLIC (default) or PRIVATE. */
    private Blog.Visibility visibility;

    /** S3 key returned by POST /blogs/images/upload-url, after the browser uploaded the image. Optional. */
    private String coverImage;

    /** INTERVIEW_EXPERIENCE, BACKEND, CAREER, CLOUD or GENERAL (default). */
    private Blog.Category category;

    /** ONLY_ME, EDITORS or ANYONE_CAN_REQUEST (default). */
    private Blog.EditPolicy editPolicy;

    /** Emails that can edit straight away; they get an email, no accept step. */
    @Size(max = 20, message = "Add at most 20 editors")
    private List<String> editors;

    /** Emails that can read a private post. */
    @Size(max = 20, message = "Add at most 20 viewers")
    private List<String> viewers;

    /** The frontend's address, used for the link in those emails. */
    private String appUrl;

}
