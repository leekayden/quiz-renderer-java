package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.util.PromptTemplates;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.components.Tasks;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.util.List;

/**
 * AI Generator (web /generate parity): describe a quiz, pick options, build
 * the full prompt (schema spec embedded), copy it or open a chat platform
 * with it pre-filled; then import the AI's JSON via New Quiz.
 */
public class GeneratorView extends JPanel implements MainFrame.Refreshable {

    private static final List<Preset> PRESETS = List.of(
            new Preset("Calculus & LaTeX",
                    "A 5-question high school/college calculus quiz on derivatives and integration. "
                            + "Include inline and display LaTeX equations ($...$ and $$...$$). "
                            + "Mix single choice, multiple choice, and fill-in-the-blank questions."),
            new Preset("Python Programming",
                    "A 6-question quiz on Python fundamentals including lists, dictionaries, "
                            + "list comprehensions, and functions. Include code snippets in markdown backticks. "
                            + "Include single choice, ordering, and matching questions."),
            new Preset("Cellular Biology",
                    "A 5-question AP Biology quiz on photosynthesis, cellular respiration, and ATP synthesis. "
                            + "Use single choice, matching (organelles to functions), and true-false questions."),
            new Preset("World History",
                    "A 5-question world history quiz covering the Renaissance and the Scientific Revolution. "
                            + "Include single choice, ordering (chronological order of events), "
                            + "and fill-in-the-blank questions."),
            new Preset("Spanish Vocabulary",
                    "A 6-question introductory Spanish quiz covering common food, family, and travel vocabulary. "
                            + "Include single choice, matching (Spanish to English), and fill-in-the-blank."));

    private record Preset(String label, String prompt) {}

    private final JTextArea promptArea = new JTextArea(5, 40);
    private final JSpinner countSpinner = new JSpinner(new SpinnerNumberModel(5, 1, 50, 1));
    private final JComboBox<String> difficultyCombo = new JComboBox<>(
            new String[]{"beginner", "intermediate", "advanced", "mixed"});
    private final JCheckBox latexBox = new JCheckBox("Include LaTeX math", true);
    private final JCheckBox coverNotesBox = new JCheckBox("Include cover notes spec", true);
    private final JTextArea coverExtra = new JTextArea(2, 40);
    private final JComboBox<String> typesCombo = new JComboBox<>(new String[]{
            "single", "multiple", "true-false", "short-answer", "ordering", "fill-blank", "matching"});
    private final DefaultListModel<String> chosenTypes = new DefaultListModel<>();
    private final JTextArea outputArea = new JTextArea(12, 50);

    public GeneratorView(MainFrame frame, com.kayde.quizrenderer.ui.AppContext ctx) {
        setLayout(new MigLayout("fill, insets 20, wrap 1", "[grow]"));
        add(Tasks.heading("AI Generator", 18f));
        add(Tasks.muted("Build a prompt for ChatGPT, Gemini, or Claude with the quiz JSON schema "
                + "attached, then import the result as a quiz."), "wrap 10");

        // ── input ─────────────────────────────────────────────────────
        JPanel input = new JPanel(new MigLayout("fillx, wrap 2, insets 12",
                "[][grow]"));
        input.setBorder(BorderFactory.createTitledBorder("Quiz requirements"));
        JPanel presets = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        presets.setOpaque(false);
        for (Preset p : PRESETS) {
            JButton b = new JButton(p.label());
            b.putClientProperty("JButton.buttonType", "flat");
            b.addActionListener(e -> promptArea.setText(p.prompt()));
            presets.add(b);
        }
        input.add(presets, "span 2, wrap");
        input.add(new JLabel("Describe the quiz:"));
        promptArea.setLineWrap(true);
        promptArea.setWrapStyleWord(true);
        input.add(new JScrollPane(promptArea), "growx, wrap");
        input.add(new JLabel("Question count:"));
        input.add(countSpinner, "wrap");
        input.add(new JLabel("Difficulty:"));
        input.add(difficultyCombo, "wrap");
        input.add(new JLabel("Question types:"));
        JPanel types = new JPanel(new MigLayout("insets 0", "[][grow][]"));
        types.setOpaque(false);
        types.add(typesCombo);
        JButton addType = new JButton("Add");
        addType.addActionListener(e -> {
            String t = (String) typesCombo.getSelectedItem();
            if (!chosenTypes.contains(t)) chosenTypes.addElement(t);
        });
        types.add(addType);
        JList<String> chosenList = new JList<>(chosenTypes);
        chosenList.setToolTipText("Question types included in the prompt");
        JScrollPane chosenScroll = new JScrollPane(chosenList);
        chosenScroll.setPreferredSize(new Dimension(200, 52));
        types.add(chosenScroll);
        input.add(types, "wrap");
        input.add(latexBox, "span 2, wrap");
        input.add(coverNotesBox, "span 2, wrap");
        input.add(new JLabel("Cover notes instructions:"));
        coverExtra.setLineWrap(true);
        coverExtra.setWrapStyleWord(true);
        input.add(new JScrollPane(coverExtra), "growx, wrap");
        JButton build = new JButton("Build prompt");
        build.addActionListener(e -> build());
        input.add(build, "span 2, alignx right");
        add(input, "growx");

        // ── output ────────────────────────────────────────────────────
        JPanel output = new JPanel(new MigLayout("fillx, wrap 1, insets 12", "[grow]"));
        output.setBorder(BorderFactory.createTitledBorder("Prompt"));
        outputArea.setLineWrap(true);
        outputArea.setWrapStyleWord(true);
        outputArea.setEditable(false);
        outputArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        output.add(new JScrollPane(outputArea), "growx, pushy 200");

        JPanel actions = new JPanel(new MigLayout("insets 0", "push[]8[]8[]8[]push"));
        JButton copy = new JButton("Copy prompt");
        copy.addActionListener(e -> copy());
        JButton chatgpt = new JButton("Open in ChatGPT");
        chatgpt.addActionListener(e -> open(currentUrls == null ? null : currentUrls.chatgpt()));
        JButton gemini = new JButton("Open in Gemini");
        gemini.addActionListener(e -> open(currentUrls == null ? null : currentUrls.gemini()));
        JButton claude = new JButton("Open in Claude");
        claude.addActionListener(e -> open(currentUrls == null ? null : currentUrls.claude()));
        actions.add(copy);
        actions.add(chatgpt);
        actions.add(gemini);
        actions.add(claude);
        output.add(actions, "growx");
        add(output, "growx, pushy");
    }

    private PromptTemplates.PlatformUrls currentUrls;

    private void build() {
        StringBuilder req = new StringBuilder(promptArea.getText().trim());
        if (!req.isEmpty()) req.append('\n');
        req.append("- Number of questions: ").append(countSpinner.getValue()).append('\n');
        req.append("- Difficulty: ").append(difficultyCombo.getSelectedItem()).append('\n');
        if (latexBox.isSelected()) req.append("- Use LaTeX for mathematical notation.\n");
        if (!chosenTypes.isEmpty()) {
            StringBuilder types = new StringBuilder();
            for (int i = 0; i < chosenTypes.size(); i++) {
                if (i > 0) types.append(", ");
                types.append(chosenTypes.get(i));
            }
            req.append("- Question types to include: ").append(types).append('\n');
        }
        String full = PromptTemplates.buildAIPrompt(req.toString(),
                coverNotesBox.isSelected(), coverExtra.getText());
        outputArea.setText(full);
        outputArea.setCaretPosition(0);
        currentUrls = PromptTemplates.platformUrls(full);
    }

    private void copy() {
        if (outputArea.getText().isBlank()) build();
        Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(outputArea.getText()), null);
        JOptionPane.showMessageDialog(this, "Prompt copied — paste it into your AI chat, "
                        + "then import the resulting JSON via Quizzes → New Quiz.",
                "Copied", JOptionPane.INFORMATION_MESSAGE);
    }

    private void open(String url) {
        if (url == null) return;
        try {
            Desktop.getDesktop().browse(new java.net.URI(url));
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Could not open browser: " + e.getMessage());
        }
    }

    @Override
    public void refresh() {
        // stateless view — nothing to reload
    }
}
