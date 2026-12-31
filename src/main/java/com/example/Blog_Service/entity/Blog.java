package com.example.Blog_Service.entity;

import java.time.LocalDateTime; 

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.mapping.Document;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Document(collection = "blogs")
@Data
@AllArgsConstructor
@NoArgsConstructor
public class Blog {

    @Id
    private String id;

    private String title;

    private String content;

    private Long authorId;

    /** Who can read it. Null on older posts means PUBLIC. */
    private Visibility visibility;

    /** Who can edit it besides the author. Null on older posts means ANYONE_CAN_REQUEST. */
    private EditPolicy editPolicy;

    /** What the post is about. Null on older posts means GENERAL. */
    private Category category;

    /** S3 key of the cover image ({@code blogs/<userId>/<uuid>.jpg}), or null. */
    private String coverImage;

    /** A short-lived link to show the cover image; filled in for responses, not stored. */
    @org.springframework.data.annotation.Transient
    private String coverImageUrl;

    /** Filled in for the stories list; not stored. */
    @org.springframework.data.annotation.Transient
    private Long likeCount;

    @CreatedDate
    private LocalDateTime createdAt;

    @LastModifiedDate
    private LocalDateTime updatedAt;

    public enum Visibility { PUBLIC, PRIVATE }

    /** INTERVIEW_EXPERIENCE: rounds and questions from a real interview. GENERAL is used when none is given. */
    public enum Category { INTERVIEW_EXPERIENCE, BACKEND, CAREER, CLOUD, GENERAL }

    /** The category, GENERAL for older posts saved without one. */
    public static Category categoryOf(Blog blog) {
        return blog.getCategory() == null ? Category.GENERAL : blog.getCategory();
    }

    /** ONLY_ME: just the author. EDITORS: the author and people they added. ANYONE_CAN_REQUEST: also readers who ask and are approved. */
    public enum EditPolicy { ONLY_ME, EDITORS, ANYONE_CAN_REQUEST }

    public static boolean isPrivate(Blog blog) {
        return blog.getVisibility() == Visibility.PRIVATE;
    }

    public static EditPolicy policyOf(Blog blog) {
        return blog.getEditPolicy() == null ? EditPolicy.ANYONE_CAN_REQUEST : blog.getEditPolicy();
    }
}
