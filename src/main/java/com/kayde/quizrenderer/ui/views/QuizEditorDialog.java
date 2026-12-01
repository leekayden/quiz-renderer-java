package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.db.LookupDao;
import com.kayde.quizrenderer.core.db.QuizDao;
import com.kayde.quizrenderer.core.db.QuizMutations;
import com.kayde.quizrenderer.core.quiz.QuizJson;
import com.kayde.quizrenderer.core.quiz.QuizValidator;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;

/**
 * New/Edit quiz dialog (web NewQuizForm/EditQuizForm parity): details form,
 * group tree multi-select, JSON editor with file import and live validation,
 * default +7-day expiry on create.
 */
public final class QuizEditorDialog extends JDialog {

    public interface SavedListener {
        void onSaved(String quizId);
    }

    private final AppContext ctx;
    private final String editQuizId;      // null = create
    private final QuizDao.QuizDetail existing;
    private final SavedListener listener;

    private final JTextField titleField = new JTextField(28);
    private final JTextArea descriptionField = new JTextArea(2, 28);
    private final JComboBox<SubjectItem> subjectCombo = new JComboBox<>();
    private final JComboBox<String> feedbackCombo = new JComboBox<>(
            new String[]{"IMMEDIATE", "DEFERRED", "NONE"});
    private final JTextField accessCodeField = new JTextField(14);
    private final JCheckBox isPublicBox = new JCheckBox("Publicly accessible (no login required)");
    private final JTextArea jsonArea = new JTextArea(14, 48);
    private final DefaultListModel<GroupItem> groupModel = new DefaultListModel<>();
    private final JList<GroupItem> groupList = new JList<>(groupModel);
    private final JLabel validationLabel = new JLabel(" ");
    private final DefaultListModel<String> errorModel = new DefaultListModel<>();

    private record SubjectItem(String id, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private record GroupItem(String id, String label, int depth) {
        @Override
        public String toString() {
            return "    ".repeat(depth) + label;
        }
    }

    private QuizEditorDialog(MainFrame owner, AppContext ctx, String editQuizId,
                             QuizDao.QuizDetail existing, SavedListener listener) {
        super(owner, editQuizId == null ? "New Quiz" : "Edit Quiz", true);
        this.ctx = ctx;
        this.editQuizId = editQuizId;
        this.existing = existing;
        this.listener = listener;
        buildUi();
        prefill();
        loadLookups();
        pack();
        setLocationRelativeTo(owner);
    }

    public static void openNew(MainFrame owner, AppContext ctx, SavedListener listener) {
        new QuizEditorDialog(owner, ctx, null, null, listener).setVisible(true);
    }

    public static void openEdit(MainFrame owner, AppContext ctx, QuizDao.QuizDetail detail,
                                SavedListener listener) {
        new QuizEditorDialog(owner, ctx, detail.row().id(), detail, listener).setVisible(true);
    }

    private void buildUi() {
        JTabbedPane editorTabs = new JTabbedPane();
        editorTabs.addTab("Details", buildDetailsTab());
        editorTabs.addTab("Access & groups", buildAccessTab());
        editorTabs.addTab("Quiz content", buildContentTab());

        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBorder(new EmptyBorder(12, 12, 10, 12));
        root.add(editorTabs, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton cancel = new JButton("Cancel");
        cancel.addActionListener(e -> dispose());
        JButton save = new JButton(editQuizId == null ? "Create quiz" : "Save changes");
        save.addActionListener(e -> save());
        actions.add(cancel);
        actions.add(save);
        root.add(actions, BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().setDefaultButton(save);
    }

    private JPanel buildDetailsTab() {
        JPanel details = new JPanel(new MigLayout(
                "fillx, wrap 2, insets 18 20 18 20", "[150!][grow]"));
        JLabel titleLabel = new JLabel("Quiz name");
        titleLabel.setLabelFor(titleField);
        details.add(titleLabel);
        details.add(titleField, "growx, wrap");

        JLabel descriptionLabel = new JLabel("Description");
        descriptionLabel.setLabelFor(descriptionField);
        descriptionField.setLineWrap(true);
        descriptionField.setWrapStyleWord(true);
        JScrollPane descriptionScroll = new JScrollPane(descriptionField);
        descriptionScroll.setPreferredSize(new Dimension(420, 92));
        details.add(descriptionLabel, "top");
        details.add(descriptionScroll, "growx, wrap");

        JLabel subjectLabel = new JLabel("Subject");
        subjectLabel.setLabelFor(subjectCombo);
        details.add(subjectLabel);
        details.add(subjectCombo, "growx, wrap");

        JLabel feedbackLabel = new JLabel("Feedback");
        feedbackLabel.setLabelFor(feedbackCombo);
        details.add(feedbackLabel);
        details.add(feedbackCombo, "growx, wrap");
        details.add(Tasks.muted("Choose when answers and explanations are revealed."),
                "skip 1, growx, wrap");
        return details;
    }

    private JPanel buildAccessTab() {
        JPanel access = new JPanel(new MigLayout(
                "fillx, wrap 2, insets 18 20 18 20", "[150!][grow]"));
        isPublicBox.setText("Allow guests to access this quiz");
        isPublicBox.getAccessibleContext().setAccessibleDescription(
                "When enabled, guests can see this quiz without signing in.");
        access.add(new JLabel("Visibility"));
        access.add(isPublicBox, "growx, wrap");

        JLabel accessCodeLabel = new JLabel("Access code");
        accessCodeLabel.setLabelFor(accessCodeField);
        access.add(accessCodeLabel);
        access.add(accessCodeField, "w 220!, wrap");
        access.add(Tasks.muted("Leave blank if no code is required."), "skip 1, growx, wrap");

        JLabel groupsLabel = new JLabel("Groups");
        groupsLabel.setLabelFor(groupList);
        access.add(groupsLabel, "top");
        groupList.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        groupList.getAccessibleContext().setAccessibleName("Groups assigned to this quiz");
        JScrollPane groupScroll = new JScrollPane(groupList);
        groupScroll.setPreferredSize(new Dimension(420, 260));
        access.add(groupScroll, "grow, pushy, wrap");
        access.add(Tasks.muted("Use Ctrl-click or Shift-click to select multiple groups."),
                "skip 1, growx");
        return access;
    }

    private JPanel buildContentTab() {
        JPanel content = new JPanel(new MigLayout(
                "fill, wrap 1, insets 12", "[grow]"));
        JPanel jsonTools = new JPanel(new MigLayout("fillx, insets 0", "[][][grow]"));
        JButton open = new JButton("Open .json file…");
        open.addActionListener(e -> openFile());
        JButton validate = new JButton("Validate");
        validate.addActionListener(e -> validate(true));
        jsonTools.add(open);
        jsonTools.add(validate);
        jsonTools.add(validationLabel, "growx");
        content.add(jsonTools, "growx");
        jsonArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        jsonArea.setTabSize(2);
        jsonArea.getAccessibleContext().setAccessibleName("Quiz content JSON");
        jsonArea.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                validate(false);
            }

            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                validate(false);
            }

            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                validate(false);
            }
        });
        JList<String> errorList = new JList<>(errorModel);
        errorList.setForeground(ThemeManager.danger());
        errorList.setBorder(new EmptyBorder(4, 8, 4, 8));
        errorList.setVisibleRowCount(-1);
        errorList.getAccessibleContext().setAccessibleName("Quiz validation errors");
        JScrollPane errorScroll = new JScrollPane(errorList);
        errorScroll.setPreferredSize(new Dimension(320, 110));
        JSplitPane editorSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT,
                new JScrollPane(jsonArea), errorScroll);
        editorSplit.setResizeWeight(0.82);
        editorSplit.setBorder(BorderFactory.createEmptyBorder());
        content.add(editorSplit, "grow, pushy");
        return content;
    }

    private void prefill() {
        if (existing == null) {
            feedbackCombo.setSelectedItem("IMMEDIATE");
            return;
        }
        titleField.setText(existing.row().title());
        descriptionField.setText(existing.row().description());
        feedbackCombo.setSelectedItem(existing.row().feedbackMode());
        accessCodeField.setText(existing.row().accessCode());
        isPublicBox.setSelected(existing.row().isPublic());
        // Pretty-print the stored JSON for editing.
        try {
            var node = com.kayde.quizrenderer.core.util.Json.mapper()
                    .readTree(existing.jsonContent());
            jsonArea.setText(com.kayde.quizrenderer.core.util.Json.mapper()
                    .writerWithDefaultPrettyPrinter().writeValueAsString(node));
        } catch (Exception e) {
            jsonArea.setText(existing.jsonContent());
        }
    }

    private void loadLookups() {
        Tasks.run("Lookups", () -> new Object[]{new LookupDao().subjects(), new LookupDao().groupTree()},
                data -> {
                    subjectCombo.removeAllItems();
                    subjectCombo.addItem(new SubjectItem("", "No subject"));
                    @SuppressWarnings("unchecked")
                    var subjects = (java.util.List<LookupDao.SubjectRow>) data[0];
                    for (LookupDao.SubjectRow s : subjects) {
                        subjectCombo.addItem(new SubjectItem(s.id(), s.name()));
                        if (existing != null && s.id().equals(existing.row().subjectId())) {
                            subjectCombo.setSelectedIndex(subjectCombo.getItemCount() - 1);
                        }
                    }
                    groupModel.clear();
                    @SuppressWarnings("unchecked")
                    var tree = (java.util.List<LookupDao.GroupTreeNode>) data[1];
                    Set<String> selected = existing == null ? Set.of()
                            : new HashSet<>(existing.groups().stream()
                            .map(QuizDao.GroupRef::groupId).toList());
                    for (LookupDao.GroupTreeNode n : tree) {
                        GroupItem item = new GroupItem(n.group().id(), n.group().name(), n.depth());
                        groupModel.addElement(item);
                        if (selected.contains(n.group().id())) {
                            groupList.addSelectionInterval(groupModel.size() - 1, groupModel.size() - 1);
                        }
                    }
                }, err -> validationLabel.setText("Could not load subjects/groups"));
    }

    private void openFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("JSON quizzes", "json"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            try {
                jsonArea.setText(Files.readString(chooser.getSelectedFile().toPath(),
                        StandardCharsets.UTF_8));
                validate(true);
            } catch (Exception e) {
                JOptionPane.showMessageDialog(this, "Could not read file: " + e.getMessage(),
                        "Open", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private QuizValidator.Result lastValidation;

    private void validate(boolean loud) {
        errorModel.clear();
        if (jsonArea.getText().isBlank()) {
            lastValidation = null;
            validationLabel.setText(" ");
            return;
        }
        lastValidation = QuizValidator.parseAndValidate(jsonArea.getText());
        if (lastValidation.ok()) {
            validationLabel.setForeground(ThemeManager.success());
            validationLabel.setText("JSON is valid");
            // Auto-fill the title if empty (web behaviour).
            if (titleField.getText().isBlank()) {
                try {
                    var node = com.kayde.quizrenderer.core.util.Json.mapper().readTree(jsonArea.getText());
                    String t = node.path("title").asText("");
                    if (!t.isBlank()) titleField.setText(t);
                } catch (Exception ignored) {
                }
            }
        } else {
            validationLabel.setForeground(ThemeManager.danger());
            validationLabel.setText(lastValidation.errors().size() + " validation error(s)");
            lastValidation.errors().forEach(errorModel::addElement);
        }
    }

    private void save() {
        if (titleField.getText().isBlank()) {
            JOptionPane.showMessageDialog(this, "Title is required.", "Save", JOptionPane.ERROR_MESSAGE);
            return;
        }
        validate(true);
        if (lastValidation == null || !lastValidation.ok()) {
            JOptionPane.showMessageDialog(this, "Fix the quiz JSON before saving.",
                    "Save", JOptionPane.ERROR_MESSAGE);
            return;
        }
        // Persist with defaults applied, exactly like the web's Zod parse.
        String json;
        try {
            QuizJson parsed = QuizJson.fromNode(com.kayde.quizrenderer.core.util.Json.mapper()
                    .readTree(jsonArea.getText()));
            json = parsed.withDefaults().toJson();
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "JSON error: " + e.getMessage(), "Save", JOptionPane.ERROR_MESSAGE);
            return;
        }
        SubjectItem subject = subjectCombo.getItemAt(subjectCombo.getSelectedIndex());
        String subjectId = subject == null ? null : subject.id();

        Tasks.run("Save quiz", () -> {
            QuizMutations m = new QuizMutations();
            if (editQuizId == null) {
                return m.create(ctx.user().id(), new QuizMutations.CreateInput(
                        titleField.getText().trim(),
                        descriptionField.getText().trim(),
                        subjectId == null || subjectId.isBlank() ? null : subjectId,
                        json,
                        (String) feedbackCombo.getSelectedItem(),
                        isPublicBox.isSelected(),
                        accessCodeField.getText(),
                        selectedGroupIds(),
                        null));
            }
            m.update(editQuizId, new QuizMutations.UpdateInput(
                    titleField.getText().trim(),
                    descriptionField.getText().trim(),
                    subjectId == null || subjectId.isBlank() ? null : subjectId,
                    json,
                    (String) feedbackCombo.getSelectedItem(),
                    isPublicBox.isSelected(),
                    accessCodeField.getText(),
                    selectedGroupIds()));
            return editQuizId;
        }, quizId -> {
            dispose();
            if (listener != null) listener.onSaved(quizId);
        }, err -> JOptionPane.showMessageDialog(this, err.getMessage(), "Save", JOptionPane.ERROR_MESSAGE));
    }

    private java.util.List<String> selectedGroupIds() {
        return groupList.getSelectedValuesList().stream().map(GroupItem::id).toList();
    }
}
