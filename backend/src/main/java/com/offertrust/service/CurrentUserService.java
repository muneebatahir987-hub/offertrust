package com.offertrust.service;

import com.offertrust.config.ApiException;
import com.offertrust.domain.Role;
import com.offertrust.domain.User;
import com.offertrust.repo.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CurrentUserService {
    private final UserRepository users;

    public User require(Authentication auth) {
        if (auth == null || auth.getName() == null) throw ApiException.unauthorized("Authentication required");
        UUID id;
        try {
            id = UUID.fromString(auth.getName());
        } catch (IllegalArgumentException e) {
            throw ApiException.unauthorized("Invalid token subject");
        }
        return users.findById(id).orElseThrow(() -> ApiException.unauthorized("User no longer exists"));
    }

    public User requireRole(Authentication auth, Role... roles) {
        User u = require(auth);
        for (Role r : roles) if (u.getRole() == r) return u;
        throw ApiException.forbidden("This action requires role " + java.util.Arrays.toString(roles));
    }
}
