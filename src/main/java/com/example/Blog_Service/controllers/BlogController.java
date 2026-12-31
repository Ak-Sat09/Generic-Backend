package com.example.Blog_Service.controllers;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.example.Blog_Service.config.JwtUtils;
import com.example.Blog_Service.dto.CreateBlogRequest;
import com.example.Blog_Service.entity.Blog;
import com.example.Blog_Service.permissions.BlogPermissionService;
import com.example.Blog_Service.permissions.PermissionException;
import com.example.Blog_Service.services.BlogEditException;
import com.example.Blog_Service.services.BlogServiceImpl;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/blogs")
@RequiredArgsConstructor
public class BlogController {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(BlogController.class);

    private final BlogServiceImpl service;
    private final JwtUtils jwtUtils;
    private final SimpMessagingTemplate messagingTemplate;
    private final BlogPermissionService permissions;
    private final com.example.Blog_Service.services.BlogDeleteService deleter;
    private final com.example.Blog_Service.services.BlogRanking ranking;
    private final com.example.Blog_Service.images.BlogImages images;

    /**
     * Step 1 of adding a cover image: asks for a link the browser uploads the image to, straight to S3.
     * Body: {"contentType": "image/jpeg", "size": 123456}. Answers uploadUrl, key, contentType, expiresAt.
     * The browser then PUTs the file to uploadUrl with that Content-Type, and sends key as coverImage.
     */
    @PostMapping("/images/upload-url")
    public ResponseEntity<?> imageUploadUrl(@RequestBody ImageUploadRequest request,
                                            @RequestHeader(value = "Authorization", required = false) String authorizationHeader) {
        Long userId = optionalUser(authorizationHeader);
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Please log in to upload an image"));
        }
        try {
            return ResponseEntity.ok(images.uploadLink(userId, request.contentType(), request.size() == null ? 0 : request.size()));
        } catch (com.example.Blog_Service.images.BlogImages.ImageException e) {
            return ResponseEntity.status(e.getStatus()).body(Map.of("message", e.getMessage()));
        }
    }

    public record ImageUploadRequest(String contentType, Long size) {
    }

    /** Fills in the short-lived link to show the cover image. */
    private Blog withImage(Blog blog) {
        if (blog != null) blog.setCoverImageUrl(images.viewUrl(blog.getCoverImage()));
        return blog;
    }

    /**
     * Publish a story. Optional: visibility (PUBLIC/PRIVATE), editPolicy (ONLY_ME/EDITORS/ANYONE_CAN_REQUEST),
     * editors and viewers (lists of emails that get access straight away), appUrl.
     */
    @PostMapping
    public ResponseEntity<?> create(
            @Valid @RequestBody CreateBlogRequest request,
            @RequestHeader("Authorization") String authorizationHeader) {

        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        Long userId = jwtUtils.getUserIdFromToken(authorizationHeader.substring(7).trim());
        if (request.getCoverImage() != null && !request.getCoverImage().isBlank() && !images.isOurKey(request.getCoverImage(), userId)) {
            return ResponseEntity.badRequest().body(Map.of("message", "Upload the cover image first"));
        }
        if (request.getCoverImage() != null && request.getCoverImage().isBlank()) request.setCoverImage(null);
        try {
            // check every email before saving anything, so a typo doesn't leave a half-shared post
            permissions.checkEmails(request.getEditors());
            permissions.checkEmails(request.getViewers());
        } catch (PermissionException e) {
            return ResponseEntity.status(e.getStatus()).body(Map.of("message", e.getMessage()));
        }
        Blog blog = service.create(request, userId);
        if (blog.getCoverImage() != null) {
            log.info("Story {} published by user {} with cover image {}", blog.getId(), userId, blog.getCoverImage());
        }
        permissions.grantOnCreate(blog, request.getEditors(), request.getViewers(), request.getAppUrl());
        return ResponseEntity.ok(withImage(blog));
    }

    /**
     * Edit a story. Needs a login, and only the author may save. Everyone watching the story live
     * receives the new version.
     */
    @PutMapping("/{id}")
    public ResponseEntity<?> update(
            @PathVariable String id,
            @RequestBody UpdateBlogRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader) {

        Long userId = authorizationHeader == null ? null
                : jwtUtils.validateToken(authorizationHeader) ? jwtUtils.getUserIdFromToken(authorizationHeader) : null;
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Please log in to edit this story"));
        }
        String cover = request.coverImage();
        if (cover != null && !cover.isBlank()) {
            Blog current = service.findById(id).orElse(null);
            boolean unchanged = current != null && cover.equals(current.getCoverImage());
            if (!unchanged && !images.isOurKey(cover, userId)) {
                return ResponseEntity.badRequest().body(Map.of("message", "Upload the cover image first"));
            }
        }
        try {
            Blog updated = withImage(service.edit(id, userId, request.title(), request.content(), cover));
            if (cover != null) {
                log.info("Story {} edited by user {}: cover image {}", id, userId,
                        cover.isBlank() ? "removed" : "set to " + cover);
            }
            messagingTemplate.convertAndSend("/topic/blog/" + updated.getId(), updated);
            return ResponseEntity.ok(updated);
        } catch (BlogEditException e) {
            HttpStatus status = switch (e.getReason()) {
                case NOT_FOUND -> HttpStatus.NOT_FOUND;
                case NOT_AUTHOR -> HttpStatus.FORBIDDEN;
                case INVALID -> HttpStatus.BAD_REQUEST;
            };
            return ResponseEntity.status(status).body(Map.of("message", e.getMessage()));
        }
    }

    /** coverImage: null keeps the current image, "" removes it, a key from /images/upload-url sets a new one. */
    public record UpdateBlogRequest(String title, String content, String coverImage) {
    }

    /** A private story answers 404 to anyone who was not given access, so its existence is not revealed. */
    @GetMapping("/{id}")
    public ResponseEntity<?> getBlogById(@PathVariable String id,
                                         @RequestHeader(value = "Authorization", required = false) String authorizationHeader) {
        Blog blog = service.findById(id).orElse(null);
        if (blog == null || !permissions.canView(blog, optionalUser(authorizationHeader))) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", "Story not found"));
        }
        return ResponseEntity.ok(withImage(blog));
    }

    /** Deletes the story with its likes, comments and sharing. Only the author can. */
    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable String id,
                                    @RequestHeader(value = "Authorization", required = false) String authorizationHeader) {
        Long userId = optionalUser(authorizationHeader);
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Please log in to delete this story"));
        }
        try {
            deleter.deleteAsOwner(id, userId);
            return ResponseEntity.noContent().build();
        } catch (BlogEditException e) {
            HttpStatus status = e.getReason() == BlogEditException.Reason.NOT_FOUND ? HttpStatus.NOT_FOUND : HttpStatus.FORBIDDEN;
            return ResponseEntity.status(status).body(Map.of("message", e.getMessage()));
        }
    }

    /**
     * Public stories, plus private ones this visitor may read, most-liked first (each with likeCount).
     * {@code ?category=INTERVIEW_EXPERIENCE} shows one category only; older posts without one count as GENERAL.
     */
    @GetMapping
    public ResponseEntity<List<Blog>> getAllBlogs(
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader,
            @RequestParam(value = "category", required = false) Blog.Category category) {
        List<Blog> visible = permissions.visibleTo(service.getAll(), optionalUser(authorizationHeader));
        if (category != null) {
            visible = visible.stream().filter(b -> Blog.categoryOf(b) == category).toList();
        }
        List<Blog> ranked = ranking.mostLikedFirst(visible);
        ranked.forEach(this::withImage);
        return ResponseEntity.ok(ranked);
    }

    /** The categories a story can have, for the frontend's filter. */
    @GetMapping("/categories")
    public ResponseEntity<Blog.Category[]> categories() {
        return ResponseEntity.ok(Blog.Category.values());
    }

    private Long optionalUser(String authorizationHeader) {
        return authorizationHeader != null && jwtUtils.validateToken(authorizationHeader)
                ? jwtUtils.getUserIdFromToken(authorizationHeader) : null;
    }
 

 


}
