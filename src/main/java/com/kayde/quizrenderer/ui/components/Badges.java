package com.kayde.quizrenderer.ui.components;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/** Small pill-shaped labels used across cards, lists and detail headers. */
public final class Badges {

    private Badges() {}

    public static JLabel pill(String text, Color fg) {
        JLabel l = new JLabel(text);
        l.setForeground(fg);
        l.setFont(l.getFont().deriveFont(10f));
        l.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(fg.brighter(), 1, true),
                new EmptyBorder(1, 5, 1, 5)));
        return l;
    }

    public static JLabel muted(String text) {
        JLabel l = new JLabel(text);
        l.setFont(l.getFont().deriveFont(10f));
        l.setBorder(new EmptyBorder(1, 5, 1, 5));
        l.setForeground(UIManager.getColor("Label.disabledForeground"));
        if (l.getForeground() == null) l.setForeground(Color.GRAY);
        return l;
    }

    public static JPanel row(JComponent... items) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.X_AXIS));
        for (JComponent item : items) {
            p.add(item);
            p.add(Box.createHorizontalStrut(4));
        }
        return p;
    }
}
