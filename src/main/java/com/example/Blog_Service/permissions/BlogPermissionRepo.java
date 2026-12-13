package com.example.Blog_Service.permissions;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BlogPermissionRepo extends MongoRepository<BlogPermission, String> {

    Optional<BlogPermission> findByTokenHash(String tokenHash);

    List<BlogPermission> findByBlogIdOrderByCreatedAtDesc(String blogId);

    List<BlogPermission> findByBlogIdAndEmailAndStatusIn(String blogId, String email, Collection<BlogPermission.Status> statuses);

    List<BlogPermission> findByEmailAndStatus(String email, BlogPermission.Status status);

    void deleteByBlogId(String blogId);
}
