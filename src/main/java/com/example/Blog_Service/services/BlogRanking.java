package com.example.Blog_Service.services;

import com.example.Blog_Service.entity.Blog;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Most-liked stories first; equal likes are ordered newest first. */
@Component
public class BlogRanking {

    private final MongoTemplate mongo;

    public BlogRanking(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public List<Blog> mostLikedFirst(List<Blog> blogs) {
        Map<String, Long> counts = likeCounts();
        blogs.forEach(b -> b.setLikeCount(counts.getOrDefault(b.getId(), 0L)));
        return blogs.stream()
                .sorted(Comparator.comparing(Blog::getLikeCount).reversed()
                        .thenComparing(Blog::getCreatedAt, Comparator.nullsLast(Comparator.<LocalDateTime>reverseOrder())))
                .toList();
    }

    /** One grouped count over all likes, instead of one query per story. */
    Map<String, Long> likeCounts() {
        Map<String, Long> counts = new HashMap<>();
        mongo.aggregate(Aggregation.newAggregation(Aggregation.group("blogId").count().as("n")), "blog_likes", Document.class)
                .forEach(d -> counts.put(String.valueOf(d.get("_id")), ((Number) d.get("n")).longValue()));
        return counts;
    }
}
