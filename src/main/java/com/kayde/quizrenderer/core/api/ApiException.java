package com.kayde.quizrenderer.core.api;

/** A failed call to the server, with the status the server answered. */
public final class ApiException extends Exception {

    private final int status;

    public ApiException(int status, String message) {
        super(message);
        this.status = status;
    }

    /** The HTTP status, or 0 when the server could not be reached at all. */
    public int status() {
        return status;
    }

    public boolean isUnauthorized() {
        return status == 401;
    }
}
