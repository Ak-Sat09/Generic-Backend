package com.example.Blog_Service.controllers;

import com.example.Blog_Service.config.JwtUtils;
import com.example.Blog_Service.dto.BlogUpdateRequest;
import com.example.Blog_Service.entity.Blog;
import com.example.Blog_Service.services.BlogEditException;
import com.example.Blog_Service.services.BlogServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;

/**
 * Older live-edit path, kept for pages still open in browsers. The frontend now saves with
 * PUT /blogs/{id}. An edit here needs the author's token in the message, or it is dropped.
 */
@Slf4j
@Controller
@RequiredArgsConstructor
public class BlogSocketController {

    private final BlogServiceImpl service;
    private final SimpMessagingTemplate messagingTemplate;
    private final JwtUtils jwtUtils;

    @MessageMapping("/edit-blog")
    public void edit(BlogUpdateRequest request) {
        Long userId = request.getToken() != null && jwtUtils.validateToken(request.getToken())
                ? jwtUtils.getUserIdFromToken(request.getToken())
                : null;
        if (userId == null) {
            log.warn("Live edit of blog {} refused: no valid login", request.getId());
            return;
        }
        try {
            Blog updated = service.updateAsAuthor(request.getId(), userId, request.getTitle(), request.getContent());
            messagingTemplate.convertAndSend("/topic/blog/" + updated.getId(), updated);
        } catch (BlogEditException e) {
            log.warn("Live edit of blog {} by user {} refused: {}", request.getId(), userId, e.getMessage());
        }
    }
}
