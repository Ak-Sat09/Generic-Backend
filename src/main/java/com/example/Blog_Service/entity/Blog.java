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

    /** Filled in for the stories list; not stored. */
    @org.springframework.data.annotation.Transient
    private Long likeCount;

    @CreatedDate
    private LocalDateTime createdAt;

    @LastModifiedDate
    private LocalDateTime updatedAt;

    public enum Visibility { PUBLIC, PRIVATE }

    /** ONLY_ME: just the author. EDITORS: the author and people they added. ANYONE_CAN_REQUEST: also readers who ask and are approved. */
    public enum EditPolicy { ONLY_ME, EDITORS, ANYONE_CAN_REQUEST }

    public static boolean isPrivate(Blog blog) {
        return blog.getVisibility() == Visibility.PRIVATE;
    }

    public static EditPolicy policyOf(Blog blog) {
        return blog.getEditPolicy() == null ? EditPolicy.ANYONE_CAN_REQUEST : blog.getEditPolicy();
    }
}
