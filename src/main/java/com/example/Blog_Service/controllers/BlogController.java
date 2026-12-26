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

    private final BlogServiceImpl service;
    private final JwtUtils jwtUtils;
    private final SimpMessagingTemplate messagingTemplate;
    private final BlogPermissionService permissions;
    private final com.example.Blog_Service.services.BlogDeleteService deleter;
    private final com.example.Blog_Service.services.BlogRanking ranking;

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
        try {
            // check every email before saving anything, so a typo doesn't leave a half-shared post
            permissions.checkEmails(request.getEditors());
            permissions.checkEmails(request.getViewers());
        } catch (PermissionException e) {
            return ResponseEntity.status(e.getStatus()).body(Map.of("message", e.getMessage()));
        }
        Blog blog = service.create(request, userId);
        permissions.grantOnCreate(blog, request.getEditors(), request.getViewers(), request.getAppUrl());
        return ResponseEntity.ok(blog);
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
        try {
            Blog updated = service.edit(id, userId, request.title(), request.content());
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

    public record UpdateBlogRequest(String title, String content) {
    }

    /** A private story answers 404 to anyone who was not given access, so its existence is not revealed. */
    @GetMapping("/{id}")
    public ResponseEntity<?> getBlogById(@PathVariable String id,
                                         @RequestHeader(value = "Authorization", required = false) String authorizationHeader) {
        Blog blog = service.findById(id).orElse(null);
        if (blog == null || !permissions.canView(blog, optionalUser(authorizationHeader))) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", "Story not found"));
        }
        return ResponseEntity.ok(blog);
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
        return ResponseEntity.ok(ranking.mostLikedFirst(visible));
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
