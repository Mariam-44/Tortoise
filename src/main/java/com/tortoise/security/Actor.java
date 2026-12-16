package com.tortoise.security;

import java.util.Objects;

import org.springframework.security.oauth2.jwt.Jwt;

import com.tortoise.user.Role;

/**
 * Who is making the request, taken from a validated JWT. Services receive this instead of
 * anything the client could fake (like a header).
 */
public record Actor(long userId, Role role) {

    public static Actor from(Jwt jwt) {
        return new Actor(Long.parseLong(jwt.getSubject()), Role.valueOf(jwt.getClaimAsString(JwtService.ROLE_CLAIM)));
    }

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    /** ADMIN manages everything; an ORGANIZER only the events they own. */
    public boolean canManageEventOwnedBy(Long organizerId) {
        return isAdmin() || (role == Role.ORGANIZER && Objects.equals(organizerId, userId));
    }

    /** The id a fan's entry is stored and drawn under. Stable and public, unlike the email. */
    public String fanId() {
        return fanIdOf(userId);
    }

    public static String fanIdOf(long userId) {
        return "user-" + userId;
    }
}
