package com.tortoise.user;

import jakarta.validation.Valid;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.tortoise.common.PageResponse;
import com.tortoise.security.Actor;
import com.tortoise.user.dto.ChangeRoleRequest;
import com.tortoise.user.dto.UserResponse;

/** ADMIN only: every path under /admin is restricted in SecurityConfig. */
@RestController
@RequestMapping("/admin/users")
public class AdminController {

    private final UserService users;

    public AdminController(UserService users) {
        this.users = users;
    }

    @GetMapping
    public PageResponse<UserResponse> list(@RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        return users.list(page, size);
    }

    @PatchMapping("/{id}/role")
    public UserResponse changeRole(@PathVariable long id, @Valid @RequestBody ChangeRoleRequest request,
                                   @AuthenticationPrincipal Jwt jwt) {
        return users.changeRole(id, request.role(), Actor.from(jwt));
    }
}
