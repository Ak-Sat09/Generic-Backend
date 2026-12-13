package com.example.Blog_Service.services;

import com.example.Blog_Service.entity.Blog;
import com.example.Blog_Service.permissions.BlogPermissionService;
import com.example.Blog_Service.repo.BlogLikeRepo;
import com.example.Blog_Service.repo.BlogRepo;
import com.example.Blog_Service.repo.CommentRepository;
import com.example.userservice.user.User;
import com.example.userservice.user.UserRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BlogDeleteAndRankingTest {

    private final BlogRepo blogs = mock(BlogRepo.class);
    private final BlogLikeRepo likes = mock(BlogLikeRepo.class);
    private final CommentRepository comments = mock(CommentRepository.class);
    private final BlogPermissionService permissions = mock(BlogPermissionService.class);
    private final BlogDeleteService deleter = new BlogDeleteService(blogs, likes, comments, permissions);

    private static Blog blog(String id, long author, LocalDateTime created) {
        Blog b = new Blog();
        b.setId(id);
        b.setAuthorId(author);
        b.setCreatedAt(created);
        return b;
    }

    @Test
    void authorDeletesStoryWithItsLikesCommentsAndSharing() {
        Blog b = blog("b1", 42L, null);
        when(blogs.findById("b1")).thenReturn(Optional.of(b));

        deleter.deleteAsOwner("b1", 42L);

        verify(likes).deleteByBlogId("b1");
        verify(comments).deleteByBlogId("b1");
        verify(permissions).deleteAllFor("b1");
        verify(blogs).delete(b);
    }

    @Test
    void nobodyElseCanDelete() {
        when(blogs.findById("b1")).thenReturn(Optional.of(blog("b1", 42L, null)));

        assertThatThrownBy(() -> deleter.deleteAsOwner("b1", 7L)).isInstanceOfSatisfying(BlogEditException.class,
                e -> assertThat(e.getReason()).isEqualTo(BlogEditException.Reason.NOT_AUTHOR));
        assertThatThrownBy(() -> deleter.deleteAsOwner("missing", 42L)).isInstanceOf(BlogEditException.class);
        verify(blogs, never()).delete(any(Blog.class));
    }

    @Test
    void mostLikedFirstThenNewest() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 13, 10, 0);
        Blog old = blog("old", 1L, now.minusDays(5));
        Blog fresh = blog("fresh", 1L, now);
        Blog popular = blog("popular", 1L, now.minusDays(9));
        Blog noDate = blog("noDate", 1L, null);
        BlogRanking ranking = new BlogRanking(null) {
            @Override
            Map<String, Long> likeCounts() {
                return Map.of("popular", 12L);
            }
        };

        List<Blog> sorted = ranking.mostLikedFirst(List.of(old, noDate, fresh, popular));

        assertThat(sorted).extracting(Blog::getId).containsExactly("popular", "fresh", "old", "noDate");
        assertThat(sorted.get(0).getLikeCount()).isEqualTo(12L);
        assertThat(sorted.get(1).getLikeCount()).isZero();
    }

    @Test
    void namesComeFromAccountsWithReaderAsFallback() {
        UserRepository users = mock(UserRepository.class);
        User priya = new User(7L, "Priya", "priya@example.com", "h", java.time.Instant.EPOCH);
        User blank = new User(8L, " ", "b@example.com", "h", java.time.Instant.EPOCH);
        when(users.findAllById(any())).thenReturn(List.of(priya, blank));

        Map<Long, String> names = new UserNames(users).of(List.of(7L, 8L, 9L));

        assertThat(UserNames.nameOr(names, 7L)).isEqualTo("Priya");
        assertThat(UserNames.nameOr(names, 8L)).isEqualTo("Reader");
        assertThat(UserNames.nameOr(names, 9L)).isEqualTo("Reader");
    }
}
