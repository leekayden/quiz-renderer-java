package com.kayde.quizrenderer.core.auth;

/** The signed-in user as seen by the whole app. */
public record SessionUser(String id, String name, String email, String role) {

    public boolean isAdmin() {
        return "ADMIN".equals(role);
    }

    public String displayName() {
        return (name == null || name.isBlank()) ? email : name;
    }
}
