package com.kayde.quizrenderer.cli;

import com.kayde.quizrenderer.core.api.Api;

/**
 * {@code --check}: confirms the server answers a public request, and prints
 * the address. Needs no account and holds no credential.
 */
final class ApiCheck {

    private static final int EXIT_OK = 0;
    private static final int EXIT_UNREACHABLE = 2;

    private ApiCheck() {
    }

    static void run(com.kayde.quizrenderer.core.config.AppConfig config) {
        Api.setBaseUrl(config.serverUrl());
        String url = Api.baseUrl();
        System.out.println("Server: " + url);
        if (Api.reachable()) {
            System.out.println("The server answered. Sign-in and data will work from this machine.");
            System.exit(EXIT_OK);
        }
        System.out.println("The server did not answer. Check your connection.");
        System.exit(EXIT_UNREACHABLE);
    }
}
