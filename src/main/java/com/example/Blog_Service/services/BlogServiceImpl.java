package com.example.Blog_Service.services;

import java.util.List;

import org.springframework.stereotype.Service;
 
import com.example.Blog_Service.dto.CreateBlogRequest;
import com.example.Blog_Service.entity.Blog; 
import com.example.Blog_Service.mapper.BlogMapper; 
import com.example.Blog_Service.permissions.BlogPermissionService;
import com.example.Blog_Service.repo.BlogRepo;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class BlogServiceImpl implements BlogService {

    private final BlogRepo repo;
    private final BlogMapper mapper;
    private final BlogPermissionService permissions;  

    @Override
    public Blog create(CreateBlogRequest request, Long userId) {
        Blog blog = mapper.toEntity(request, userId);
        return repo.save(blog);
    }

    public java.util.Optional<Blog> findById(String blogId) {
        return repo.findById(blogId);
    }

    @Override
    public Blog getById(String blogId) {
        return repo.findById(blogId)
                .orElseThrow(() -> new RuntimeException("Blog not found"));
    }
 

    @Override
    public List<Blog> getAll() {
        return repo.findAll();
    } 
 

    /**
     * Only the author, or someone the author invited as editor, may change it. Title and content are checked before anything is saved.
     */
    @Override
    public Blog edit(String id, Long userId, String title, String content) {
        return edit(id, userId, title, content, null);
    }

    /**
     * Same as {@link #edit(String, Long, String, String)}, and also sets the cover image: null keeps it,
     * an empty string removes it, a key replaces it (the caller checks the key is valid).
     */
    public Blog edit(String id, Long userId, String title, String content, String coverImage) {
        if (title == null || title.isBlank() || title.trim().length() > 200) {
            throw new BlogEditException(BlogEditException.Reason.INVALID, "Title must be 1 to 200 characters");
        }
        if (content == null || content.isBlank() || content.length() > 100_000) {
            throw new BlogEditException(BlogEditException.Reason.INVALID, "Content must be 1 to 100000 characters");
        }
        Blog blog = repo.findById(id)
                .orElseThrow(() -> new BlogEditException(BlogEditException.Reason.NOT_FOUND, "Story not found"));
        if (!permissions.canEdit(blog, userId)) {
            throw new BlogEditException(BlogEditException.Reason.NOT_AUTHOR, "Only the author and invited editors can edit this story");
        }
        blog.setTitle(title.trim());
        blog.setContent(content);
        if (coverImage != null) blog.setCoverImage(coverImage.isBlank() ? null : coverImage);
        blog.setUpdatedAt(java.time.LocalDateTime.now());
        return repo.save(blog);
    }


    
    
}
