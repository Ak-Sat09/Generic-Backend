package com.example.Blog_Service.permissions;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BlogPermissionRepo extends MongoRepository<BlogPermission, String> {

    Optional<BlogPermission> findByTokenHash(String tokenHash);

    List<BlogPermission> findByBlogIdOrderByCreatedAtDesc(String blogId);

    Optional<BlogPermission> findFirstByBlogIdAndEmailAndStatusIn(String blogId, String email, Collection<BlogPermission.Status> statuses);

    boolean existsByBlogIdAndUserIdAndStatus(String blogId, Long userId, BlogPermission.Status status);

    List<BlogPermission> findByUserIdAndStatus(Long userId, BlogPermission.Status status);
}
