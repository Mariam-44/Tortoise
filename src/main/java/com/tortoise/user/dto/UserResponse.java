package com.tortoise.user.dto;

import java.time.Instant;

import com.tortoise.user.Role;
import com.tortoise.user.User;

/** A user as the API shows them. The password hash never leaves the server. */
public record UserResponse(Long id, String email, String displayName, Role role, Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.getRole(), user.getCreatedAt());
    }
}
