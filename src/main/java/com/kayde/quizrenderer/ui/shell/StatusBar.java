package com.kayde.quizrenderer.ui.shell;

import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.theme.Palette;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.Timer;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/**
 * Window footer: connection state on the left, background activity and the
 * signed-in account on the right.
 *
 * <p>Gives the app one honest place to report state. A spinning bar appears
 * while any {@code Tasks} job runs, so slow database work is visible instead
 * of the window appearing frozen.
 *
 * <p>Short-lived confirmations ("Copied!") use {@link #flash(String)}: the
 * message appears here for a moment and the steady connection text returns on
 * its own, so a copy does not interrupt the user with a modal dialog.
 */
public final class StatusBar extends JPanel {

    public enum Connection {
        UNKNOWN,
        ONLINE,
        OFFLINE
    }

    private static final int FLASH_MILLIS = 2000;

    private final JLabel message = Labels.small(I18n.tr("status.ready"));
    private final JLabel account = Labels.small("");
    private final JProgressBar activity = new JProgressBar();
    private final ConnectionDot dot = new ConnectionDot();
    private final Timer flashTimer;

    /** Text and colour to return to once a flash has run its course. */
    private String steadyText = I18n.tr("status.ready");
    private Color steadyColor;

    public StatusBar() {
        this(FLASH_MILLIS);
    }

    /** Package-private: a short delay keeps the flash test fast. */
    StatusBar(int flashMillis) {
        super(new MigLayout("insets 6 14 6 14, fillx", "[]4[grow]push[]12[]", "[]"));
        setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Palette.border()));

        activity.setIndeterminate(true);
        activity.setPreferredSize(new Dimension(72, 6));
        activity.setVisible(false);
        activity.setBorderPainted(false);
        flashTimer = new Timer(flashMillis, e -> restoreSteady());
        flashTimer.setRepeats(false);

        add(dot, "aligny center");
        add(message, "aligny center, growx");
        add(activity, "aligny center");
        add(account, "aligny center");
        setConnection(Connection.UNKNOWN, I18n.tr("status.connecting"));
    }

    public void setMessage(String text) {
        String label = text == null || text.isBlank() ? I18n.tr("status.ready") : text;
        steadyText = label;
        steadyColor = Palette.mutedText();
        show(label, steadyColor);
    }

    public void setProblem(String text) {
        steadyText = text == null ? "" : text;
        steadyColor = Palette.danger();
        show(steadyText, steadyColor);
    }

    public void setConnection(Connection connection, String text) {
        dot.setConnection(connection);
        String label = text;
        if (label == null || label.isBlank()) {
            label = switch (connection) {
                case ONLINE -> I18n.tr("status.connected");
                case OFFLINE -> I18n.tr("status.offline");
                default -> I18n.tr("status.connecting");
            };
        }
        steadyText = label;
        steadyColor = connection == Connection.OFFLINE ? Palette.danger() : Palette.mutedText();
        show(steadyText, steadyColor);
    }

    /**
     * Shows a short confirmation, then returns to the steady message.
     *
     * <p>Used for actions whose whole result is "it worked" — copying a
     * prompt or a document. A dialog for that would have to be dismissed for
     * no gain.
     */
    public void flash(String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        show(text, Palette.success());
        flashTimer.restart();
    }

    public void setAccount(String text) {
        account.setText(text == null ? "" : text);
    }

    /** Called from {@code Tasks} with the number of running jobs. */
    public void setBusy(int runningTasks) {
        boolean busy = runningTasks > 0;
        if (activity.isVisible() != busy) {
            activity.setVisible(busy);
            revalidate();
        }
    }

    /** Exposed for tests: the text currently on show. */
    public String messageText() {
        return message.getText();
    }

    private void restoreSteady() {
        show(steadyText, steadyColor == null ? Palette.mutedText() : steadyColor);
    }

    private void show(String text, Color color) {
        message.setText(text == null ? "" : text);
        message.setForeground(color);
    }

    /** Small painted state dot — no glyph or icon font needed. */
    private static final class ConnectionDot extends JPanel {

        private Connection connection = Connection.UNKNOWN;

        ConnectionDot() {
            setOpaque(false);
            setPreferredSize(new Dimension(10, 10));
            setToolTipText(I18n.tr("status.connectionTooltip"));
        }

        void setConnection(Connection value) {
            this.connection = value;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON);
                Color color = switch (connection) {
                    case ONLINE -> Palette.success();
                    case OFFLINE -> Palette.danger();
                    default -> Palette.mutedText();
                };
                g.setColor(color);
                g.fillOval(1, 1, getWidth() - 2, getHeight() - 2);
            } finally {
                g.dispose();
            }
        }
    }
}
