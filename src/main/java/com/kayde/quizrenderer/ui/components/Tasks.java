package com.kayde.quizrenderer.ui.components;

import javax.swing.*;
import java.awt.*;
import java.awt.font.TextAttribute;
import java.util.Map;
import java.util.function.Consumer;

/** Small async helper: runs DB/network work off the EDT, results on the EDT. */
public final class Tasks {

    private Tasks() {}

    public static <T> void run(String description, TaskBody<T> body,
                               Consumer<T> onSuccess, Consumer<Exception> onError) {
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return body.run();
            }

            @Override
            protected void done() {
                try {
                    onSuccess.accept(get());
                } catch (Exception e) {
                    if (onError != null) {
                        onError.accept(e);
                    } else {
                        JOptionPane.showMessageDialog(null,
                                description + " failed:\n" + e.getMessage(),
                                "Error", JOptionPane.ERROR_MESSAGE);
                    }
                }
            }
        }.execute();
    }

    @FunctionalInterface
    public interface TaskBody<T> {
        T run() throws Exception;
    }

    // ── label helpers ──────────────────────────────────────────────────────

    public static JLabel heading(String text, float size) {
        JLabel l = new JLabel(text);
        l.setFont(l.getFont().deriveFont(Font.BOLD, size));
        return l;
    }

    public static JLabel muted(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(UIManager.getColor("Label.disabledForeground"));
        if (l.getForeground() == null) l.setForeground(Color.GRAY);
        return l;
    }

    public static JButton linkLike(String text, Runnable action) {
        JButton b = new JButton(text);
        b.setBorderPainted(false);
        b.setContentAreaFilled(false);
        b.setOpaque(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setForeground(UIManager.getColor("Component.accentColor"));
        if (b.getForeground() == null) b.setForeground(new Color(0x3B6CEC));
        Map<TextAttribute, Object> attrs = Map.of(TextAttribute.UNDERLINE, TextAttribute.UNDERLINE_ON);
        b.setFont(b.getFont().deriveFont(attrs));
        b.addActionListener(e -> action.run());
        return b;
    }
}
