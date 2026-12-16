package com.tortoise.user.dto;

import jakarta.validation.constraints.NotNull;

import com.tortoise.user.Role;

public record ChangeRoleRequest(@NotNull Role role) {
}
