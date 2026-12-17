package com.capstone.backend.user;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ProfileRequest(
    @NotNull @Size(max = 255) String name,
    @NotNull @Size(max = 255) String university,
    @NotNull @Size(max = 255) String major,
    @NotNull @Size(max = 255) String desiredRole,
    @NotNull @Size(max = 255) String techStack,
    @NotNull @Size(max = 1000) String introduction,
    @NotNull @Size(max = 255) String availability,
    @NotNull @Size(max = 255) String profileVisibility
) {}
