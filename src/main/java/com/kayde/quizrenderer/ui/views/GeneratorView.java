package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.core.util.PromptTemplates;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.Refreshable;
import com.kayde.quizrenderer.ui.UiMetrics;
import com.kayde.quizrenderer.ui.components.Buttons;
import com.kayde.quizrenderer.ui.components.Dialogs;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.shell.Navigator;
import com.kayde.quizrenderer.ui.theme.Typography;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;

/**
 * AI generator: describe a quiz, choose options, and read the prompt the app
 * would send — JSON schema included — as it is assembled.
 *
 * <p>The prompt is not something you ask for: it is the current state of the
 * form. It is rebuilt whenever a field changes, so it is never out of date when
 * you copy it.
 */
public final class GeneratorView extends JPanel implements Refreshable {

    /** Keystrokes arrive faster than a full rebuild is worth; let them settle. */
    private static final int REBUILD_DELAY_MS = 180;

    private final Navigator navigator;
    private final AppContext ctx;

    private final JTextArea request = textArea(4);
    private final JCheckBox coverNotes = new JCheckBox(I18n.tr("generator.includeCoverNotes"), false);
    private final JLabel extraLabel = new JLabel(I18n.tr("generator.coverNotesInstructions"));
    private final JTextArea coverExtra = textArea(2);
    private final JTextArea output = outputArea();
    private final JScrollPane promptScroll = inputScroll(output);
    private final Timer rebuildTimer = new Timer(REBUILD_DELAY_MS, e -> rebuild());

    public GeneratorView(Navigator navigator, AppContext ctx) {
        super(new MigLayout("fill, insets " + UiMetrics.PAGE_INSET + ", wrap 1", "[grow]"));
        this.navigator = navigator;
        this.ctx = ctx;
        rebuildTimer.setRepeats(false);

        add(Panels.header(I18n.tr("generator.title"),
                I18n.tr("generator.description"), null), "growx");

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT,
                Panels.pageScroll(requirements()), promptOutput());
        split.setBorder(javax.swing.BorderFactory.createEmptyBorder());
        split.setResizeWeight(0.35);
        split.setContinuousLayout(true);
        add(split, "grow, pushy, gaptop " + UiMetrics.SECTION_GAP);

        updateCoverExtraState();
        watchForm();
        rebuild();
    }

    private JPanel requirements() {
        JPanel card = new JPanel(new MigLayout("fillx, insets 14, wrap 2", "[160!][grow]"));
        card.setBorder(javax.swing.BorderFactory.createTitledBorder(I18n.tr("generator.requirements")));

        JLabel requestLabel = new JLabel(I18n.tr("generator.describe"));
        requestLabel.setLabelFor(request);
        card.add(requestLabel, "top");
        JScrollPane requestScroll = inputScroll(request);
        requestScroll.setPreferredSize(new Dimension(0, 88));
        requestScroll.setMinimumSize(new Dimension(0, 72));
        card.add(requestScroll, "growx");
        card.add(Labels.small(I18n.tr("generator.describeHint")),
                "skip 1, growx, wrap");

        card.add(coverNotes, "skip 1, wrap");

        extraLabel.setLabelFor(coverExtra);
        card.add(extraLabel, "top");
        JScrollPane extraScroll = inputScroll(coverExtra);
        extraScroll.setPreferredSize(new Dimension(0, 62));
        extraScroll.setMinimumSize(new Dimension(0, 52));
        card.add(extraScroll, "growx, wrap");
        return card;
    }

    private JPanel promptOutput() {
        JPanel panel = new JPanel(new MigLayout("fill, insets 14, wrap 1", "[grow]"));
        panel.setBorder(javax.swing.BorderFactory.createTitledBorder(I18n.tr("generator.prompt")));

        panel.add(Labels.small(I18n.tr("generator.promptHint")), "growx");

        output.setToolTipText(I18n.tr("generator.promptTooltip"));
        promptScroll.setMinimumSize(new Dimension(0, 140));
        panel.add(promptScroll, "grow, pushy, gaptop 6");

        JButton copyButton = Buttons.secondary(I18n.tr("generator.copyPrompt"), this::copy);
        JButton chatgpt = Buttons.flat(I18n.tr("generator.openInChatGPT"),
                () -> openPlatform(PromptTemplates.PlatformUrls::chatgpt));
        JButton gemini = Buttons.flat(I18n.tr("generator.openInGemini"),
                () -> openPlatform(PromptTemplates.PlatformUrls::gemini));
        JButton claude = Buttons.flat(I18n.tr("generator.openInClaude"),
                () -> openPlatform(PromptTemplates.PlatformUrls::claude));
        JPanel actions = ctx.isLoggedIn()
                ? Panels.actions(copyButton, chatgpt, gemini, claude,
                Buttons.primary(I18n.tr("menu.file.newQuiz"),
                        () -> QuizEditorDialog.openNew(navigator.window(), ctx, id -> { })))
                : Panels.actions(copyButton, chatgpt, gemini, claude);
        panel.add(actions, "growx, gaptop 6");
        return panel;
    }

    private static JTextArea textArea(int rows) {
        JTextArea area = new JTextArea(rows, 40);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setMargin(new Insets(6, 8, 6, 8));
        return area;
    }

    private static JTextArea outputArea() {
        JTextArea area = new JTextArea(10, 48);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(Typography.mono(12f));
        area.setMargin(new Insets(8, 10, 8, 10));
        return area;
    }

    private static JScrollPane inputScroll(JComponent view) {
        JScrollPane scroll = new JScrollPane(view);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        return scroll;
    }

    /**
     * Every control that contributes to the prompt asks for a rebuild. The
     * short delay exists because a text area fires one event per keystroke and
     * the assembled prompt runs to several thousand characters.
     */
    private void watchForm() {
        request.getDocument().addDocumentListener(rebuildOnEdit());
        coverExtra.getDocument().addDocumentListener(rebuildOnEdit());
        coverNotes.addActionListener(e -> {
            updateCoverExtraState();
            scheduleRebuild();
        });
    }

    private void updateCoverExtraState() {
        boolean enabled = coverNotes.isSelected();
        extraLabel.setEnabled(enabled);
        coverExtra.setEnabled(enabled);
    }

    private DocumentListener rebuildOnEdit() {
        return new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                scheduleRebuild();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                scheduleRebuild();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                scheduleRebuild();
            }
        };
    }

    private void scheduleRebuild() {
        rebuildTimer.restart();
    }

    /** Builds the prompt now, keeping the reader's place in the text. */
    private void rebuild() {
        rebuildTimer.stop();

        String requirements = requirementsText(request.getText());

        String full = PromptTemplates.buildAIPrompt(requirements,
                coverNotes.isSelected(), coverExtra.getText());
        if (full.equals(output.getText())) {
            return;
        }
        JScrollBar bar = promptScroll.getVerticalScrollBar();
        int previous = bar.getValue();
        output.setText(full);
        output.setCaretPosition(0);
        // setText resets the viewport; put the reader back where they were.
        SwingUtilities.invokeLater(() -> bar.setValue(Math.min(previous, bar.getMaximum())));
    }

    /**
     * The requirement lines that sit above the JSON schema. Kept apart from the
     * widgets so the wording can be checked without a window.
     */
    static String requirementsText(String request) {
        return request == null ? "" : request.trim();
    }

    private void copy() {
        flushRebuild();
        Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(output.getText()), null);
        navigator.status(I18n.tr("status.copied"));
    }

    private void openPlatform(java.util.function.Function<PromptTemplates.PlatformUrls, String> pick) {
        flushRebuild();
        String url = pick.apply(PromptTemplates.platformUrls(output.getText()));
        if (url == null) {
            return;
        }
        try {
            java.awt.Desktop.getDesktop().browse(new java.net.URI(url));
        } catch (Exception error) {
            Dialogs.error(navigator.window(), I18n.tr("generator.openBrowser"),
                    I18n.tr("generator.openBrowserError", Dialogs.describe(error)));
        }
    }

    /** A pending edit must land before the prompt is copied or sent out. */
    private void flushRebuild() {
        if (rebuildTimer.isRunning()) {
            rebuild();
        }
    }

    @Override
    public void refresh() {
        rebuild();
    }
}
