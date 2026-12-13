package com.example.Blog_Service.permissions;

import com.example.Blog_Service.config.JwtUtils;
import com.example.Blog_Service.entity.Blog;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/**
 * Sharing a story by email, edit requests and post settings, like Google Docs. Errors come back as {@code { "message": ... }}.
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

    /** What the current visitor may do on the story; works logged out too. */
    @GetMapping("/blogs/{blogId}/access")
    ResponseEntity<?> access(@PathVariable String blogId, @RequestHeader(value = AUTH, required = false) String auth) {
        return ResponseEntity.ok(permissions.access(blogId, optionalUser(auth)));
    }

    @GetMapping("/blogs/{blogId}/permissions")
    ResponseEntity<?> people(@PathVariable String blogId, @RequestHeader(value = AUTH, required = false) String auth) {
        return ResponseEntity.ok(permissions.people(blogId, requireUser(auth)));
    }

    /** Adds a person straight away as EDITOR (default) or VIEWER and emails them. */
    @PostMapping("/blogs/{blogId}/permissions")
    ResponseEntity<?> grant(@PathVariable String blogId, @RequestBody GrantRequest request,
                            @RequestHeader(value = AUTH, required = false) String auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(permissions.grant(blogId, requireUser(auth), request.email(), request.role(), request.appUrl()));
    }

    /** Owner changes who can read (PUBLIC/PRIVATE) and who can edit (ONLY_ME/EDITORS/ANYONE_CAN_REQUEST). */
    @PatchMapping("/blogs/{blogId}/settings")
    ResponseEntity<?> settings(@PathVariable String blogId, @RequestBody SettingsRequest request,
                               @RequestHeader(value = AUTH, required = false) String auth) {
        return ResponseEntity.ok(permissions.updateSettings(blogId, requireUser(auth), request.visibility(), request.editPolicy()));
    }

    /** A reader asks to edit; the author gets an email with Approve / Decline. */
    @PostMapping("/blogs/{blogId}/edit-requests")
    ResponseEntity<?> requestEdit(@PathVariable String blogId, @RequestBody(required = false) LinkRequest request,
                                  @RequestHeader(value = AUTH, required = false) String auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(permissions.requestEdit(blogId, requireUser(auth), request == null ? null : request.appUrl()));
    }

    @PostMapping("/blogs/{blogId}/permissions/{permissionId}/approve")
    ResponseEntity<?> approveById(@PathVariable String blogId, @PathVariable String permissionId,
                                  @RequestBody(required = false) LinkRequest request,
                                  @RequestHeader(value = AUTH, required = false) String auth) {
        return ResponseEntity.ok(permissions.answerById(blogId, permissionId, requireUser(auth), true, appUrl(request)));
    }

    @PostMapping("/blogs/{blogId}/permissions/{permissionId}/decline")
    ResponseEntity<?> declineById(@PathVariable String blogId, @PathVariable String permissionId,
                                  @RequestBody(required = false) LinkRequest request,
                                  @RequestHeader(value = AUTH, required = false) String auth) {
        return ResponseEntity.ok(permissions.answerById(blogId, permissionId, requireUser(auth), false, appUrl(request)));
    }

    /** The author's page from the request email. Needs the author's login, not just the link. */
    @GetMapping("/requests/{token}")
    ResponseEntity<?> request(@PathVariable String token, @RequestHeader(value = AUTH, required = false) String auth) {
        return ResponseEntity.ok(permissions.request(token, requireUser(auth)));
    }

    @PostMapping("/requests/{token}/approve")
    ResponseEntity<?> approve(@PathVariable String token, @RequestBody(required = false) LinkRequest request,
                              @RequestHeader(value = AUTH, required = false) String auth) {
        return ResponseEntity.ok(permissions.answerByToken(token, requireUser(auth), true, appUrl(request)));
    }

    @PostMapping("/requests/{token}/decline")
    ResponseEntity<?> declineRequest(@PathVariable String token, @RequestBody(required = false) LinkRequest request,
                                     @RequestHeader(value = AUTH, required = false) String auth) {
        return ResponseEntity.ok(permissions.answerByToken(token, requireUser(auth), false, appUrl(request)));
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

    private static String appUrl(LinkRequest request) {
        return request == null ? null : request.appUrl();
    }

    record GrantRequest(String email, BlogPermission.Role role, String appUrl) {
    }

    record SettingsRequest(Blog.Visibility visibility, Blog.EditPolicy editPolicy) {
    }

    record LinkRequest(String appUrl) {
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
