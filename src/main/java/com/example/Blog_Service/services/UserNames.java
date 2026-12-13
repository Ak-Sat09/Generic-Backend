package com.example.Blog_Service.services;

import com.example.userservice.user.User;
import com.example.userservice.user.UserRepository;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Looks up display names for many user ids in one database call. */
@Component
public class UserNames {

    static final String FALLBACK = "Reader";

    private final UserRepository users;

    public UserNames(UserRepository users) {
        this.users = users;
    }

    public Map<Long, String> of(Collection<Long> ids) {
        Map<Long, String> names = new HashMap<>();
        if (ids.isEmpty()) return names;
        users.findAllById(ids.stream().filter(Objects::nonNull).distinct().toList())
                .forEach(u -> names.put(u.getId(), display(u)));
        return names;
    }

    public static String display(User user) {
        return StringUtils.hasText(user.getName()) ? user.getName().trim() : FALLBACK;
    }

    public static String nameOr(Map<Long, String> names, Long id) {
        return names.getOrDefault(id, FALLBACK);
    }
}
