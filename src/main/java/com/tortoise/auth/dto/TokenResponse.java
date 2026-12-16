package com.tortoise.auth.dto;

import com.tortoise.user.Role;

/** Send {@code accessToken} back as {@code Authorization: Bearer <accessToken>}. */
public record TokenResponse(String accessToken, String tokenType, long expiresIn, Long userId, Role role) {
}
