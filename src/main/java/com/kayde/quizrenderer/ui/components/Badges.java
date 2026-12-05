package com.kayde.quizrenderer.ui.components;

import com.kayde.quizrenderer.ui.theme.Palette;
import com.kayde.quizrenderer.ui.theme.Typography;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;
import java.awt.Color;

/** Small pill labels for metadata rows (subject, visibility, source app). */
public final class Badges {

    private Badges() {
    }

    /** Outlined pill in a semantic colour, e.g. "Access code required". */
    public static JLabel pill(String text, Color color) {
        JLabel label = new JLabel(text);
        label.setForeground(color);
        label.setFont(Typography.small());
        label.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Palette.tint(color, 0.45f), 1, true),
                new EmptyBorder(2, 8, 2, 8)));
        return label;
    }

    /** Neutral outlined chip for metadata tags. */
    public static JLabel chip(String text) {
        JLabel label = new JLabel(text);
        label.setForeground(Palette.mutedText());
        label.setFont(Typography.small());
        label.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Palette.border(), 1, true),
                new EmptyBorder(2, 8, 2, 8)));
        return label;
    }

    /** Plain, muted label used between pills. */
    public static JLabel muted(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Typography.small());
        label.setForeground(Palette.mutedText());
        label.setBorder(new EmptyBorder(1, 6, 1, 6));
        return label;
    }

    /** A horizontal row of badges with even spacing. */
    public static JPanel row(JComponent... items) {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.X_AXIS));
        for (JComponent item : items) {
            panel.add(item);
        }
        return panel;
    }
}
