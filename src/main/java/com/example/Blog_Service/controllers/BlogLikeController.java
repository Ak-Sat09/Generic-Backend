package com.example.Blog_Service.controllers;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.example.Blog_Service.config.JwtUtils;
import com.example.Blog_Service.services.BlogLikeServiceImpl;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/likes")
@RequiredArgsConstructor
public class BlogLikeController {

    private final BlogLikeServiceImpl likeService;
    private final JwtUtils jwtUtils;
    private final com.example.Blog_Service.repo.BlogLikeRepo likeRepo;
    private final com.example.Blog_Service.services.UserNames userNames;

    @PostMapping("/blogs/{blogId}")
    public ResponseEntity<?> likeOrUnlike(
            @PathVariable String blogId,
            @RequestHeader("Authorization") String authorizationHeader) {

        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        Long userId;
        try {
            String token = authorizationHeader.substring(7).trim();
            userId = jwtUtils.getUserIdFromToken(token);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        boolean liked = likeService.toggleLike(blogId, userId);

        return ResponseEntity.ok(
                java.util.Map.of(
                        "blogId", blogId,
                        "liked", liked));
    }

    /**
     * Like count, whether the current visitor liked it (when logged in), and the names of the
     * latest 50 people who liked it, newest first, like Instagram.
     */
    @GetMapping("/blogs/{blogId}/count")
    public ResponseEntity<?> getLikeCount(
            @PathVariable String blogId,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader) {
        Long userId = authorizationHeader != null && jwtUtils.validateToken(authorizationHeader)
                ? jwtUtils.getUserIdFromToken(authorizationHeader) : null;
        java.util.List<com.example.Blog_Service.entity.BlogLike> latest = likeRepo.findTop50ByBlogIdOrderByLikedAtDesc(blogId);
        java.util.Map<Long, String> names = userNames.of(latest.stream().map(com.example.Blog_Service.entity.BlogLike::getUserId).toList());
        java.util.List<java.util.Map<String, Object>> people = latest.stream()
                .map(l -> java.util.Map.<String, Object>of("userId", l.getUserId(),
                        "name", com.example.Blog_Service.services.UserNames.nameOr(names, l.getUserId())))
                .toList();
        return ResponseEntity.ok(java.util.Map.of(
                "likes", likeService.getLikeCount(blogId),
                "likedByMe", userId != null && likeRepo.existsByBlogIdAndUserId(blogId, userId),
                "people", people));
    }
}
