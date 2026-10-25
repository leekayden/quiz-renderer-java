package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.components.MarkdownPane;
import com.kayde.quizrenderer.ui.components.Tasks;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Quiz format documentation (web /docs parity): renders the bundled
 * quiz-format.md and quiz-prompt.md with copy buttons.
 */
public class DocsView extends JPanel implements MainFrame.Refreshable {

    private final JTabbedPane tabs = new JTabbedPane();

    public DocsView(MainFrame frame, com.kayde.quizrenderer.ui.AppContext ctx) {
        setLayout(new MigLayout("fill, insets 20, wrap 1", "[grow]"));
        add(Tasks.heading("Quiz Format Documentation", 18f));
        add(Tasks.muted("Everything about the JSON quiz format and the AI prompt template."), "wrap 8");

        tabs.addTab("Quiz format", docPanel("/docs/quiz-format.md"));
        tabs.addTab("Prompt template", docPanel("/docs/quiz-prompt.md"));
        add(tabs, "grow, pushy");
    }

    private JComponent docPanel(String resource) {
        JPanel panel = new JPanel(new MigLayout("fill, wrap 1, insets 8", "[grow]"));
        String markdown = resource(resource);

        JPanel actions = new JPanel(new MigLayout("insets 0", "push[]push"));
        JButton copy = new JButton("Copy as raw markdown");
        copy.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new StringSelection(markdown), null);
            JOptionPane.showMessageDialog(this, "Copied.", "Docs", JOptionPane.INFORMATION_MESSAGE);
        });
        actions.add(copy);
        panel.add(actions, "growx, wrap");

        MarkdownPane pane = new MarkdownPane();
        pane.setFont(pane.getFont().deriveFont(12f));
        pane.setMarkdown(markdown);
        panel.add(new JScrollPane(pane) {{
            getVerticalScrollBar().setUnitIncrement(24);
            setPreferredSize(new Dimension(0, 0));
        }}, "grow, pushy");
        return panel;
    }

    private static String resource(String path) {
        try (InputStream in = DocsView.class.getResourceAsStream(path)) {
            if (in == null) return "# Missing resource " + path;
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "# Could not load " + path;
        }
    }

    @Override
    public void refresh() {
        // static content
    }
}
