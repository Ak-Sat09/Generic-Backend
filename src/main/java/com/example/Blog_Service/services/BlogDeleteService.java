package com.example.Blog_Service.services;

import com.example.Blog_Service.entity.Blog;
import com.example.Blog_Service.permissions.BlogPermissionService;
import com.example.Blog_Service.repo.BlogLikeRepo;
import com.example.Blog_Service.repo.BlogRepo;
import com.example.Blog_Service.repo.CommentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Deletes a story for good, together with its likes, comments and sharing. */
@Service
public class BlogDeleteService {

    private static final Logger log = LoggerFactory.getLogger(BlogDeleteService.class);

    private final BlogRepo blogs;
    private final BlogLikeRepo likes;
    private final CommentRepository comments;
    private final BlogPermissionService permissions;

    public BlogDeleteService(BlogRepo blogs, BlogLikeRepo likes, CommentRepository comments, BlogPermissionService permissions) {
        this.blogs = blogs;
        this.likes = likes;
        this.comments = comments;
        this.permissions = permissions;
    }

    /** Only the author may delete. Editors can change a story but not delete it. */
    public void deleteAsOwner(String blogId, Long userId) {
        Blog blog = blogs.findById(blogId)
                .orElseThrow(() -> new BlogEditException(BlogEditException.Reason.NOT_FOUND, "Story not found"));
        if (userId == null || !userId.equals(blog.getAuthorId())) {
            throw new BlogEditException(BlogEditException.Reason.NOT_AUTHOR, "Only the author can delete this story");
        }
        likes.deleteByBlogId(blogId);
        comments.deleteByBlogId(blogId);
        permissions.deleteAllFor(blogId);
        blogs.delete(blog);
        log.info("User {} deleted blog {}", userId, blogId);
    }
}
