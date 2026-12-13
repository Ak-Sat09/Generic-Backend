package com.example.Blog_Service.services;

import com.example.Blog_Service.entity.Blog;
import com.example.Blog_Service.mapper.BlogMapper;
import com.example.Blog_Service.repo.BlogRepo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BlogEditTest {

    private final BlogRepo repo = mock(BlogRepo.class);
    private final BlogServiceImpl service = new BlogServiceImpl(repo, mock(BlogMapper.class));
    private Blog blog;

    @BeforeEach
    void setUp() {
        blog = new Blog();
        blog.setId("b1");
        blog.setTitle("Old title");
        blog.setContent("Old content");
        blog.setAuthorId(42L);
        when(repo.findById("b1")).thenReturn(Optional.of(blog));
        when(repo.save(any(Blog.class))).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void authorCanEdit() {
        Blog updated = service.updateAsAuthor("b1", 42L, "  New title ", "New content");

        assertThat(updated.getTitle()).isEqualTo("New title");
        assertThat(updated.getContent()).isEqualTo("New content");
        assertThat(updated.getUpdatedAt()).isNotNull();
    }

    @Test
    void someoneElseCannotEdit() {
        assertReason(() -> service.updateAsAuthor("b1", 7L, "Hacked", "Hacked"), BlogEditException.Reason.NOT_AUTHOR);
        assertReason(() -> service.updateAsAuthor("b1", null, "Hacked", "Hacked"), BlogEditException.Reason.NOT_AUTHOR);
        assertThat(blog.getTitle()).isEqualTo("Old title");
        verify(repo, never()).save(any());
    }

    @Test
    void missingStoryAndEmptyTextAreRefused() {
        when(repo.findById("nope")).thenReturn(Optional.empty());

        assertReason(() -> service.updateAsAuthor("nope", 42L, "Title", "Content"), BlogEditException.Reason.NOT_FOUND);
        assertReason(() -> service.updateAsAuthor("b1", 42L, " ", "Content"), BlogEditException.Reason.INVALID);
        assertReason(() -> service.updateAsAuthor("b1", 42L, "Title", ""), BlogEditException.Reason.INVALID);
        assertReason(() -> service.updateAsAuthor("b1", 42L, "x".repeat(201), "Content"), BlogEditException.Reason.INVALID);
    }

    private static void assertReason(Runnable call, BlogEditException.Reason reason) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(BlogEditException.class, e -> assertThat(e.getReason()).isEqualTo(reason));
    }
}
