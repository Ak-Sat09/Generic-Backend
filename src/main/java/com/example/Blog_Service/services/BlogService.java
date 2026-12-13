package com.example.Blog_Service.services;

import java.util.List;
 
import com.example.Blog_Service.dto.CreateBlogRequest;
import com.example.Blog_Service.entity.Blog; 

public interface BlogService {

    Blog create(CreateBlogRequest request, Long userId);

    Blog getById(String blogId);
 

    List<Blog> getAll();

    Blog updateAsAuthor(String id, Long userId, String title, String content);

}
