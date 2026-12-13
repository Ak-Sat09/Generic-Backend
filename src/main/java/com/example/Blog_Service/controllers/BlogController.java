package com.example.Blog_Service.controllers;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.example.Blog_Service.config.JwtUtils;
import com.example.Blog_Service.dto.CreateBlogRequest;
import com.example.Blog_Service.entity.Blog;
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

    @PostMapping
    public ResponseEntity<Blog> create(
            @Valid @RequestBody CreateBlogRequest request,
            @RequestHeader("Authorization") String authorizationHeader) {

        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        Long userId = jwtUtils.getUserIdFromToken(authorizationHeader.substring(7).trim());
        Blog blog = service.create(request, userId);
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
            Blog updated = service.updateAsAuthor(id, userId, request.title(), request.content());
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

    @GetMapping("/{id}")
    public ResponseEntity<Blog> getBlogById(@PathVariable String id) {
        Blog blog = service.getById(id);
        return ResponseEntity.ok(blog);
    }

    @GetMapping
    public ResponseEntity<List<Blog>> getAllBlogs() {
        return ResponseEntity.ok(service.getAll());
    }
 

 


}
