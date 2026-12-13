package com.example.Blog_Service.permissions;

import com.example.Blog_Service.config.JwtUtils;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/**
 * Sharing edit access by email, like Google Docs. Errors come back as {@code { "message": ... }}.
 */
@RestController
class BlogPermissionController {

    private static final String AUTH = "Authorization";

    private final BlogPermissionService permissions;
    private final JwtUtils jwtUtils;

    BlogPermissionController(BlogPermissionService permissions, JwtUtils jwtUtils) {
        this.permissions = permissions;
        this.jwtUtils = jwtUtils;
    }

    /** Whether the current visitor owns or can edit the story; works logged out too. */
    @GetMapping("/blogs/{blogId}/access")
    ResponseEntity<?> access(@PathVariable String blogId, @RequestHeader(value = AUTH, required = false) String auth) {
        return ResponseEntity.ok(permissions.access(blogId, optionalUser(auth)));
    }

    @GetMapping("/blogs/{blogId}/permissions")
    ResponseEntity<?> people(@PathVariable String blogId, @RequestHeader(value = AUTH, required = false) String auth) {
        return ResponseEntity.ok(permissions.people(blogId, requireUser(auth)));
    }

    @PostMapping("/blogs/{blogId}/permissions")
    ResponseEntity<?> invite(@PathVariable String blogId, @RequestBody InviteRequest request,
                             @RequestHeader(value = AUTH, required = false) String auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(permissions.invite(blogId, requireUser(auth), request.email(), request.appUrl()));
    }

    @PostMapping("/blogs/{blogId}/permissions/{permissionId}/resend")
    ResponseEntity<?> resend(@PathVariable String blogId, @PathVariable String permissionId,
                             @RequestBody(required = false) InviteRequest request,
                             @RequestHeader(value = AUTH, required = false) String auth) {
        return ResponseEntity.ok(permissions.resend(blogId, requireUser(auth), permissionId, request == null ? null : request.appUrl()));
    }

    @DeleteMapping("/blogs/{blogId}/permissions/{permissionId}")
    ResponseEntity<?> revoke(@PathVariable String blogId, @PathVariable String permissionId,
                             @RequestHeader(value = AUTH, required = false) String auth) {
        return ResponseEntity.ok(permissions.revoke(blogId, requireUser(auth), permissionId));
    }

    @GetMapping("/blogs/shared-with-me")
    ResponseEntity<?> sharedWithMe(@RequestHeader(value = AUTH, required = false) String auth) {
        return ResponseEntity.ok(permissions.sharedWith(requireUser(auth)));
    }

    @GetMapping("/invites/{token}")
    ResponseEntity<?> invitation(@PathVariable String token) {
        return ResponseEntity.ok(permissions.invitation(token));
    }

    @PostMapping("/invites/{token}/accept")
    ResponseEntity<?> accept(@PathVariable String token, @RequestHeader(value = AUTH, required = false) String auth) {
        return ResponseEntity.ok(permissions.accept(token, requireUser(auth)));
    }

    @PostMapping("/invites/{token}/decline")
    ResponseEntity<?> decline(@PathVariable String token) {
        return ResponseEntity.ok(permissions.decline(token));
    }

    private Long optionalUser(String auth) {
        return auth != null && jwtUtils.validateToken(auth) ? jwtUtils.getUserIdFromToken(auth) : null;
    }

    private Long requireUser(String auth) {
        Long userId = optionalUser(auth);
        if (userId == null) {
            throw new PermissionException(HttpStatus.UNAUTHORIZED, "Please log in first");
        }
        return userId;
    }

    record InviteRequest(String email, String appUrl) {
    }

    @Order(Ordered.HIGHEST_PRECEDENCE)
    @RestControllerAdvice(assignableTypes = BlogPermissionController.class)
    static class Errors {

        @ExceptionHandler(PermissionException.class)
        ResponseEntity<Map<String, String>> refused(PermissionException e) {
            return ResponseEntity.status(e.getStatus()).body(Map.of("message", e.getMessage()));
        }
    }
}
