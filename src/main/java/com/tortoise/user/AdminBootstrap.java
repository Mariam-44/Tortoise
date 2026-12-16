package com.tortoise.user;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Creates the first ADMIN at startup from TORTOISE_ADMIN_EMAIL / TORTOISE_ADMIN_PASSWORD, if both are
 * set and the account doesn't exist yet. Nobody can sign up as an admin, so this is the only way in.
 * Safe to leave set: it never changes an existing account.
 */
@Component
class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserRepository users;
    private final UserService userService;
    private final String email;
    private final String password;

    AdminBootstrap(UserRepository users, UserService userService,
                   @Value("${tortoise.admin.email:}") String email,
                   @Value("${tortoise.admin.password:}") String password) {
        this.users = users;
        this.userService = userService;
        this.email = email;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email.isBlank() || password.isBlank()) {
            return;
        }
        if (users.findByEmailIgnoreCase(email).isPresent()) {
            return;
        }
        if (password.length() < 12) {
            throw new IllegalStateException("tortoise.admin.password must be at least 12 characters");
        }
        userService.create(email, password, "Administrator", Role.ADMIN);
        log.info("Created the initial admin account {}", email);
    }
}
