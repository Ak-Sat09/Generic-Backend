package com.example.Blog_Service;

import com.example.Blog_Service.dto.CreateBlogRequest;
import com.example.Blog_Service.entity.Blog;
import com.example.Blog_Service.mapper.BlogMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BlogCategoryTest {

    @Test
    void newPostsKeepTheirCategoryAndDefaultToGeneral() {
        BlogMapper mapper = new BlogMapper();
        CreateBlogRequest request = new CreateBlogRequest();
        request.setTitle("Interview Experience – Java Developer – Paytm");
        request.setContent("Round 1");
        request.setCategory(Blog.Category.INTERVIEW_EXPERIENCE);
        assertThat(mapper.toEntity(request, 1L).getCategory()).isEqualTo(Blog.Category.INTERVIEW_EXPERIENCE);

        request.setCategory(null);
        assertThat(mapper.toEntity(request, 1L).getCategory()).isEqualTo(Blog.Category.GENERAL);
    }

    @Test
    void olderPostsWithoutACategoryCountAsGeneral() {
        Blog old = new Blog();
        assertThat(Blog.categoryOf(old)).isEqualTo(Blog.Category.GENERAL);
        old.setCategory(Blog.Category.CAREER);
        assertThat(Blog.categoryOf(old)).isEqualTo(Blog.Category.CAREER);
    }
}
