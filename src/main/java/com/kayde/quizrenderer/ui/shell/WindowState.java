package com.kayde.quizrenderer.ui.shell;

import javax.swing.JFrame;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/**
 * Remembers a window's size, position and maximised state between runs.
 *
 * <p>A desktop app that opens at the same default size every time feels like a
 * web page in a frame. The saved rectangle is validated against the current
 * screens, so a window saved on a disconnected monitor still opens on screen.
 */
public final class WindowState {

    private static final String X = "x";
    private static final String Y = "y";
    private static final String WIDTH = "width";
    private static final String HEIGHT = "height";
    private static final String MAXIMIZED = "maximized";
    private static final int MIN_VISIBLE = 120;

    private final JFrame frame;
    private final Preferences prefs;

    private WindowState(JFrame frame, String key) {
        this.frame = frame;
        this.prefs = Preferences.userNodeForPackage(WindowState.class).node("window/" + key);
    }

    /** Restores the saved geometry and starts saving it when the window closes. */
    public static void install(JFrame frame, String key) {
        WindowState state = new WindowState(frame, key);
        state.restore();
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                state.save();
            }
        });
    }

    /** Restores geometry; falls back to centring when nothing is stored. */
    public void restore() {
        int width = prefs.getInt(WIDTH, frame.getWidth());
        int height = prefs.getInt(HEIGHT, frame.getHeight());
        int x = prefs.getInt(X, Integer.MIN_VALUE);
        int y = prefs.getInt(Y, Integer.MIN_VALUE);

        frame.setSize(Math.max(width, frame.getMinimumSize().width),
                Math.max(height, frame.getMinimumSize().height));

        boolean placed = x != Integer.MIN_VALUE && y != Integer.MIN_VALUE
                && isOnScreen(new Rectangle(x, y, frame.getWidth(), frame.getHeight()));
        if (placed) {
            frame.setLocation(x, y);
        } else {
            frame.setLocationRelativeTo(null);
        }
        if (prefs.getBoolean(MAXIMIZED, false)) {
            frame.setExtendedState(frame.getExtendedState() | JFrame.MAXIMIZED_BOTH);
        }
    }

    public void save() {
        boolean maximized = (frame.getExtendedState() & JFrame.MAXIMIZED_BOTH) != 0;
        prefs.putBoolean(MAXIMIZED, maximized);
        if (!maximized) {
            prefs.putInt(WIDTH, frame.getWidth());
            prefs.putInt(HEIGHT, frame.getHeight());
            prefs.putInt(X, frame.getX());
            prefs.putInt(Y, frame.getY());
        }
        try {
            prefs.flush();
        } catch (BackingStoreException ignored) {
            // Preferences are a convenience; failing to store them is harmless.
        }
    }

    private static boolean isOnScreen(Rectangle bounds) {
        for (java.awt.GraphicsDevice device : GraphicsEnvironment
                .getLocalGraphicsEnvironment().getScreenDevices()) {
            Rectangle screen = device.getDefaultConfiguration().getBounds();
            Rectangle overlap = screen.intersection(bounds);
            if (overlap.width >= MIN_VISIBLE && overlap.height >= MIN_VISIBLE) {
                return true;
            }
        }
        return false;
    }
}
