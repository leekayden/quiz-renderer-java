package com.kayde.quizrenderer.ui.components;

import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.theme.Palette;

import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import java.awt.Component;
import java.awt.Dimension;

/**
 * One place for messages and confirmations.
 *
 * <p>Every dialog gets an explicit title, the parent window (so it stays on
 * top of the right window) and a readable message: exceptions are reduced to
 * their root cause instead of {@code java.lang.RuntimeException: ...}.
 * Destructive confirmations put the focus on Cancel.
 */
public final class Dialogs {

    private Dialogs() {
    }

    public static void info(Component parent, String title, String message) {
        JOptionPane.showMessageDialog(parent, message, title, JOptionPane.INFORMATION_MESSAGE);
    }

    public static void warn(Component parent, String title, String message) {
        JOptionPane.showMessageDialog(parent, message, title, JOptionPane.WARNING_MESSAGE);
    }

    public static void error(Component parent, String title, String message) {
        JOptionPane.showMessageDialog(parent, message, title, JOptionPane.ERROR_MESSAGE);
    }

    public static void error(Component parent, String title, Throwable error) {
        JOptionPane.showMessageDialog(parent, describe(error), title, JOptionPane.ERROR_MESSAGE);
    }

    /** Yes/No style confirmation with an explicit action label. */
    public static boolean confirm(Component parent, String title, String message,
                                  String confirmLabel) {
        return choose(parent, title, message, confirmLabel, JOptionPane.QUESTION_MESSAGE);
    }

    /** Confirmation for an action that deletes or discards data. */
    public static boolean confirmDestructive(Component parent, String title, String message,
                                             String confirmLabel) {
        return choose(parent, title, message, confirmLabel, JOptionPane.WARNING_MESSAGE);
    }

    /** Single-line text input; empty when the user cancels. */
    public static String ask(Component parent, String title, String label, String initialValue) {
        JTextField field = new JTextField(initialValue == null ? "" : initialValue, 24);
        JPanel panel = new JPanel();
        panel.setLayout(new java.awt.BorderLayout(0, 6));
        panel.add(new JLabel(label), java.awt.BorderLayout.NORTH);
        panel.add(field, java.awt.BorderLayout.CENTER);
        field.selectAll();
        int choice = JOptionPane.showConfirmDialog(parent, panel, title,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        return choice == JOptionPane.OK_OPTION ? field.getText() : "";
    }

    /** Long, scrollable text (release notes, validation output). */
    public static void scrollable(Component parent, String title, String heading, String text) {
        JTextArea area = new JTextArea(text, 12, 58);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setCaretPosition(0);
        area.setFont(com.kayde.quizrenderer.ui.theme.Typography.mono(12f));
        JScrollPane scroll = Panels.scroll(area);
        scroll.setPreferredSize(new Dimension(560, 260));

        JPanel panel = new JPanel(new java.awt.BorderLayout(0, 8));
        panel.add(new JLabel(heading), java.awt.BorderLayout.NORTH);
        panel.add(scroll, java.awt.BorderLayout.CENTER);
        JOptionPane.showMessageDialog(parent, panel, title, JOptionPane.INFORMATION_MESSAGE);
    }

    /** Root-cause message, never a stack trace. */
    public static String describe(Throwable error) {
        if (error == null) {
            return I18n.tr("common.unknownError");
        }
        Throwable cause = error;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        String message = cause.getMessage();
        if (message == null || message.isBlank()) {
            return cause.getClass().getSimpleName() + " (" + I18n.tr("dialogs.noDetails") + ")";
        }
        return message;
    }

    /** Semantic message text: errors in the danger colour inside a body area. */
    public static JLabel inlineError(String message) {
        JLabel label = Labels.muted(message);
        label.setForeground(Palette.danger());
        return label;
    }

    private static boolean choose(Component parent, String title, String message,
                                  String confirmLabel, int messageType) {
        Object[] options = {confirmLabel, I18n.tr("common.cancel")};
        int choice = JOptionPane.showOptionDialog(parent, message, title,
                JOptionPane.DEFAULT_OPTION, messageType, null, options, options[1]);
        return choice == 0;
    }
}
