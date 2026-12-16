package com.tortoise.user;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tortoise.common.PageResponse;
import com.tortoise.common.error.ApiException;
import com.tortoise.common.error.Constraints;
import com.tortoise.common.error.ErrorCode;
import com.tortoise.security.Actor;
import com.tortoise.user.dto.UserResponse;

@Service
public class UserService {

    static final int BCRYPT_MAX_BYTES = 72;
    private static final String EMAIL_CONSTRAINT = "users_email_unique";

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public UserService(UserRepository users, PasswordEncoder passwordEncoder, Clock clock) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    /** Public sign-up always creates a FAN. Only an ADMIN can make someone an ORGANIZER. */
    @Transactional
    public User register(String email, String password, String displayName) {
        return create(email, password, displayName, Role.FAN);
    }

    @Transactional
    public User create(String email, String password, String displayName, Role role) {
        if (password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Password must be at most 72 bytes");
        }
        Instant now = clock.instant();
        User user = new User(normalize(email), passwordEncoder.encode(password), displayName.strip(), role, now);
        try {
            return users.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            if (Constraints.violated(ex, EMAIL_CONSTRAINT)) {
                throw new ApiException(ErrorCode.EMAIL_TAKEN, "An account with this email already exists");
            }
            throw ex;
        }
    }

    @Transactional(readOnly = true)
    public UserResponse get(long id) {
        return UserResponse.from(findOrThrow(id));
    }

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> list(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "page must be >= 0 and size between 1 and 100");
        }
        return PageResponse.from(users.findAll(PageRequest.of(page, size, Sort.by("id"))), UserResponse::from);
    }

    /**
     * ADMIN only (enforced in SecurityConfig). An admin can't change their own role, so the system
     * can't be left without an admin by accident. The new role applies from the user's next login;
     * tokens already issued keep the old role until they expire.
     */
    @Transactional
    public UserResponse changeRole(long userId, Role newRole, Actor admin) {
        if (admin.userId() == userId) {
            throw new ApiException(ErrorCode.INVALID_STATE_TRANSITION, "You can't change your own role");
        }
        User user = findOrThrow(userId);
        user.changeRole(newRole, clock.instant());
        return UserResponse.from(user);
    }

    private User findOrThrow(long id) {
        return users.findById(id)
                .orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND, "User " + id + " doesn't exist"));
    }

    static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }
}
