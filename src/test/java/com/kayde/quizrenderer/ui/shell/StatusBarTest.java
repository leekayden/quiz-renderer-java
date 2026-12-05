package com.kayde.quizrenderer.ui.shell;

import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Copying a prompt used to raise a dialog. The footer now says "Copied!" for a
 * moment and then returns to the connection state — this pins that behaviour
 * down, because it is the only feedback the copy gives.
 */
class StatusBarTest {

    @Test
    void flashShowsTheConfirmationAndThenReturnsToTheSteadyMessage() throws Exception {
        StatusBar bar = new StatusBar(150);
        bar.setConnection(StatusBar.Connection.ONLINE, "Connected to quiz-db");

        assertThat(bar.messageText()).isEqualTo("Connected to quiz-db");

        bar.flash("Copied!");
        assertThat(bar.messageText()).isEqualTo("Copied!");

        assertThat(readUntil(bar, "Connected to quiz-db", 3000))
                .as("the steady connection message comes back on its own")
                .isEqualTo("Connected to quiz-db");
    }

    @Test
    void aProblemMessageStaysAfterAFlash() throws Exception {
        StatusBar bar = new StatusBar(120);
        bar.setProblem("Offline — check your connection");
        bar.flash("Copied!");

        assertThat(readUntil(bar, "Offline — check your connection", 3000))
                .isEqualTo("Offline — check your connection");
    }

    /** Polls the label on the event thread until it shows {@code expected}. */
    private static String readUntil(StatusBar bar, String expected, long budgetMillis)
            throws Exception {
        long deadline = System.currentTimeMillis() + budgetMillis;
        AtomicReference<String> text = new AtomicReference<>("");
        while (System.currentTimeMillis() < deadline) {
            SwingUtilities.invokeAndWait(() -> text.set(bar.messageText()));
            if (expected.equals(text.get())) {
                return text.get();
            }
            Thread.sleep(20);
        }
        return text.get();
    }
}
