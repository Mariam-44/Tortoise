package com.tortoise.auth;

import java.util.Optional;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tortoise.auth.dto.TokenResponse;
import com.tortoise.common.error.ApiException;
import com.tortoise.common.error.ErrorCode;
import com.tortoise.security.JwtService;
import com.tortoise.user.User;
import com.tortoise.user.UserRepository;

@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    /** Compared against when the email doesn't exist, so a wrong email takes as long as a wrong password. */
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.dummyHash = passwordEncoder.encode("timing-equalizer-not-a-real-password");
    }

    /**
     * The same error for "no such email" and "wrong password", and roughly the same time, so the
     * endpoint can't be used to find out which emails have accounts.
     */
    @Transactional(readOnly = true)
    public TokenResponse login(String email, String password) {
        Optional<User> user = users.findByEmailIgnoreCase(email.strip());
        String hash = user.map(User::getPasswordHash).orElse(dummyHash);
        boolean matches = passwordEncoder.matches(password, hash);
        if (user.isEmpty() || !matches) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "Email or password is wrong");
        }
        return tokenFor(user.get());
    }

    public TokenResponse tokenFor(User user) {
        JwtService.IssuedToken token = jwtService.issue(user);
        return new TokenResponse(token.value(), "Bearer", token.expiresInSeconds(), user.getId(), user.getRole());
    }
}
