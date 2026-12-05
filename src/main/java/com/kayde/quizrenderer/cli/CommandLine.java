package com.kayde.quizrenderer.cli;

import com.kayde.quizrenderer.App;
import com.kayde.quizrenderer.core.config.AppConfig;

/**
 * Command-line dispatch.
 *
 * <p>No arguments starts the UI. Everything else is a short-lived headless
 * command with a documented exit code, so scripts can rely on it.
 */
public final class CommandLine {

    private static final int EXIT_USAGE = 64;

    private CommandLine() {
    }

    public static void run(String[] args) throws Exception {
        if (args.length == 0) {
            App.startUi(AppConfig.load());
            return;
        }

        String command = args[0].toLowerCase();
        switch (command) {
            case "--help", "-h", "/?" -> {
                printUsage();
            }
            case "--version", "-v" -> System.out.println("quiz-renderer-java " + App.VERSION);
            case "--check" -> ApiCheck.run(AppConfig.load());
            case "--shot" -> ScreenshotHarness.run(AppConfig.load(),
                    args.length > 1 ? args[1] : "login",
                    args.length > 2 ? args[2] : null);
            default -> {
                System.err.println("Unknown option: " + args[0]);
                printUsage();
                System.exit(EXIT_USAGE);
            }
        }
    }

    private static void printUsage() {
        System.out.println("""
                quiz-renderer-java %s

                Usage: quiz-renderer-java [option]

                  (no option)         Start the desktop application
                  --check             Check that the server answers and exit
                  --shot TARGET [USER]
                                      Render a window to build/shot-TARGET.png
                                      TARGET: login | main | main:VIEW | main:detail | main:attempt[:N]
                                            | attempt:SCREEN[:light|:dark|:windows]
                                      SCREEN: cover | notes | workspace | all | all-end | results,
                                            from a quiz held in memory
                                      USER: sign in as this administrator before rendering,
                                            for screens behind the sign-in
                  --version           Print the version
                  --help              Show this text

                Configuration: %s
                """.formatted(App.VERSION, AppConfig.CONFIG_FILE));
    }
}
