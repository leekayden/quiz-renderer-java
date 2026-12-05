package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.i18n.I18n;

import com.kayde.quizrenderer.core.api.LookupDao;
import com.kayde.quizrenderer.core.api.QuizDao;
import com.kayde.quizrenderer.core.api.QuizMutations;
import com.kayde.quizrenderer.core.quiz.QuizJson;
import com.kayde.quizrenderer.core.quiz.QuizValidator;
import com.kayde.quizrenderer.core.util.Json;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.components.Buttons;
import com.kayde.quizrenderer.ui.components.Dialogs;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.theme.Palette;
import com.kayde.quizrenderer.ui.theme.Typography;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.WindowConstants;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Create or edit a quiz: details, access and groups, and the JSON content with
 * live validation.
 */
public final class QuizEditorDialog extends JDialog {

    public interface SavedListener {
        void onSaved(String quizId);
    }

    private final AppContext ctx;
    private final String editQuizId;
    private final QuizDao.QuizDetail existing;
    private final SavedListener listener;

    private final JTextField titleField = new JTextField(28);
    private final JTextArea descriptionField = new JTextArea(2, 28);
    private final JComboBox<SubjectItem> subjectCombo = new JComboBox<>();
    private final JComboBox<String> feedbackCombo = feedbackCombo();
    private final JTextField accessCodeField = new JTextField(14);
    private final JCheckBox publicBox = new JCheckBox(I18n.tr("quizEditor.allowGuests"));
    private final JTextArea jsonArea = new JTextArea(14, 52);
    private final DefaultListModel<GroupItem> groupModel = new DefaultListModel<>();
    private final JList<GroupItem> groupList = new JList<>(groupModel);
    private final DefaultListModel<String> errorModel = new DefaultListModel<>();
    private final JLabel validationLabel = Labels.small(" ");
    private final JButton saveButton;

    private QuizValidator.Result lastValidation;

    private record SubjectItem(String id, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private record GroupItem(String id, String label, int depth) {
        @Override
        public String toString() {
            return "    ".repeat(Math.max(0, depth)) + label;
        }
    }

    private QuizEditorDialog(Window owner, AppContext ctx, String editQuizId,
                             QuizDao.QuizDetail existing, SavedListener listener) {
        super(owner, editQuizId == null ? I18n.tr("quizEditor.newTitle") : I18n.tr("quizEditor.editTitle"),
                ModalityType.APPLICATION_MODAL);
        this.ctx = ctx;
        this.editQuizId = editQuizId;
        this.existing = existing;
        this.listener = listener;
        this.saveButton = Buttons.primary(editQuizId == null ? I18n.tr("quizEditor.create") : I18n.tr("quizEditor.saveChanges"),
                this::save);

        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setContentPane(buildContent());
        prefill();
        loadLookups();
        installEscape();
        pack();
        setMinimumSize(new Dimension(760, 620));
        setLocationRelativeTo(owner);
        getRootPane().setDefaultButton(saveButton);
    }

    public static void openNew(Window owner, AppContext ctx, SavedListener listener) {
        new QuizEditorDialog(owner, ctx, null, null, listener).setVisible(true);
    }

    public static void openEdit(Window owner, AppContext ctx, QuizDao.QuizDetail detail,
                                SavedListener listener) {
        new QuizEditorDialog(owner, ctx, detail.row().id(), detail, listener).setVisible(true);
    }

    private JPanel buildContent() {
        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab(I18n.tr("quizEditor.tab.details"), detailsTab());
        tabs.addTab(I18n.tr("quizEditor.tab.access"), accessTab());
        tabs.addTab(I18n.tr("quizEditor.tab.content"), contentTab());

        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBorder(BorderFactory.createEmptyBorder(12, 12, 10, 12));
        root.add(tabs, BorderLayout.CENTER);
        root.add(Panels.actions(Buttons.secondary(I18n.tr("common.cancel"), this::dispose), saveButton),
                BorderLayout.SOUTH);
        return root;
    }

    /** The combo holds the stored codes; the user sees their translated names. */
    private static JComboBox<String> feedbackCombo() {
        JComboBox<String> combo = new JComboBox<>(new String[]{"IMMEDIATE", "DEFERRED", "NONE"});
        combo.setRenderer((list, value, index, selected, focus) -> {
            String key = switch (value) {
                case "IMMEDIATE" -> "quizDetail.feedback.immediate";
                case "DEFERRED" -> "quizDetail.feedback.deferred";
                default -> "quizDetail.feedback.none";
            };
            javax.swing.DefaultListCellRenderer renderer = new javax.swing.DefaultListCellRenderer();
            return renderer.getListCellRendererComponent(list, I18n.tr(key), index, selected, focus);
        });
        return combo;
    }

    private JPanel detailsTab() {
        JPanel panel = form();
        addField(panel, I18n.tr("quizEditor.field.name"), titleField);

        descriptionField.setLineWrap(true);
        descriptionField.setWrapStyleWord(true);
        JScrollPane descriptionScroll = Panels.scroll(descriptionField);
        descriptionScroll.setPreferredSize(new Dimension(440, 96));
        addBlock(panel, I18n.tr("quizEditor.field.description"), descriptionScroll);

        addField(panel, I18n.tr("quizEditor.field.subject"), subjectCombo);
        addField(panel, I18n.tr("quizEditor.field.feedback"), feedbackCombo);
        panel.add(Labels.small(I18n.tr("quizEditor.feedbackHint")),
                "skip 1, growx");
        return panel;
    }

    private JPanel accessTab() {
        JPanel panel = form();
        publicBox.getAccessibleContext().setAccessibleDescription(
                I18n.tr("quizEditor.publicDescription"));
        panel.add(new JLabel(I18n.tr("quizEditor.visibility")));
        panel.add(publicBox, "wrap");

        addField(panel, I18n.tr("quizEditor.field.accessCode"), accessCodeField);
        panel.add(Labels.small(I18n.tr("quizEditor.accessCodeHint")), "skip 1, growx");

        groupList.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        groupList.getAccessibleContext().setAccessibleName(I18n.tr("quizEditor.groupsName"));
        JScrollPane groupScroll = Panels.scroll(groupList);
        groupScroll.setPreferredSize(new Dimension(440, 300));
        addBlock(panel, "Groups", groupScroll);
        panel.add(Labels.small(I18n.tr("quizEditor.groupsHint")),
                "skip 1, growx");
        return panel;
    }

    private JPanel contentTab() {
        JPanel panel = new JPanel(new MigLayout("fill, insets 12, wrap 1", "[grow]"));

        JPanel tools = new JPanel(new MigLayout("insets 0, fillx", "[][][grow]"));
        tools.add(Buttons.secondary(I18n.tr("quizEditor.openFile"), this::openFile));
        tools.add(Buttons.secondary(I18n.tr("quizEditor.validate"), () -> validate(true)));
        tools.add(validationLabel, "growx");
        panel.add(tools, "growx");

        jsonArea.setFont(Typography.mono(12f));
        jsonArea.setTabSize(2);
        jsonArea.getAccessibleContext().setAccessibleName(I18n.tr("quizEditor.jsonName"));
        jsonArea.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                validate(false);
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                validate(false);
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                validate(false);
            }
        });

        JList<String> errorList = new JList<>(errorModel);
        errorList.setForeground(Palette.danger());
        errorList.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        errorList.getAccessibleContext().setAccessibleName(I18n.tr("quizEditor.errorsName"));
        JScrollPane errorScroll = Panels.scroll(errorList);
        errorScroll.setPreferredSize(new Dimension(320, 110));

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT,
                Panels.scroll(jsonArea), errorScroll);
        split.setResizeWeight(0.82);
        split.setBorder(BorderFactory.createEmptyBorder());
        panel.add(split, "grow, pushy");
        return panel;
    }

    private JPanel form() {
        return new JPanel(new MigLayout("fillx, wrap 2, insets 16 18 16 18", "[150!][grow]"));
    }

    private void addField(JPanel panel, String label, JComponent field) {
        JLabel caption = new JLabel(label);
        caption.setLabelFor(field);
        panel.add(caption);
        panel.add(field, "growx, wrap");
    }

    private void addBlock(JPanel panel, String label, JComponent field) {
        JLabel caption = new JLabel(label);
        caption.setLabelFor(field);
        panel.add(caption, "top");
        panel.add(field, "growx, wrap");
    }

    private void installEscape() {
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        getRootPane().getActionMap().put("close", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                dispose();
            }
        });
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
        publicBox.setSelected(existing.row().isPublic());
        try {
            var node = Json.mapper().readTree(existing.jsonContent());
            jsonArea.setText(Json.mapper().writerWithDefaultPrettyPrinter()
                    .writeValueAsString(node));
        } catch (Exception error) {
            jsonArea.setText(existing.jsonContent());
        }
    }

    private void loadLookups() {
        Tasks.run("Subjects and groups",
                () -> new Lookups(new LookupDao().subjects(), new LookupDao().groupTree()),
                lookups -> {
                    subjectCombo.removeAllItems();
                    subjectCombo.addItem(new SubjectItem("", I18n.tr("quizEditor.noSubject")));
                    for (LookupDao.SubjectRow subject : lookups.subjects()) {
                        subjectCombo.addItem(new SubjectItem(subject.id(), subject.name()));
                        if (existing != null && subject.id().equals(existing.row().subjectId())) {
                            subjectCombo.setSelectedIndex(subjectCombo.getItemCount() - 1);
                        }
                    }
                    Set<String> selected = existing == null ? Set.of()
                            : new HashSet<>(existing.groups().stream()
                            .map(QuizDao.GroupRef::groupId).toList());
                    groupModel.clear();
                    for (LookupDao.GroupTreeNode node : lookups.groups()) {
                        groupModel.addElement(new GroupItem(node.group().id(),
                                node.group().name(), node.depth()));
                        if (selected.contains(node.group().id())) {
                            groupList.addSelectionInterval(groupModel.size() - 1,
                                    groupModel.size() - 1);
                        }
                    }
                },
                error -> validationLabel.setText(I18n.tr("quizEditor.lookupsError")));
    }

    private void openFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter(I18n.tr("quizEditor.fileFilter"), "json"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        try {
            jsonArea.setText(Files.readString(chooser.getSelectedFile().toPath(),
                    StandardCharsets.UTF_8));
            validate(true);
        } catch (Exception error) {
            Dialogs.error(this, I18n.tr("quizEditor.openFileTitle"),
                    I18n.tr("quizEditor.readError", Dialogs.describe(error)));
        }
    }

    private void validate(boolean announce) {
        errorModel.clear();
        if (jsonArea.getText().isBlank()) {
            lastValidation = null;
            validationLabel.setText(" ");
            return;
        }
        lastValidation = QuizValidator.parseAndValidate(jsonArea.getText());
        if (lastValidation.ok()) {
            validationLabel.setForeground(Palette.success());
            validationLabel.setText(I18n.tr("quizEditor.jsonValid"));
            autoFillTitle();
        } else {
            validationLabel.setForeground(Palette.danger());
            validationLabel.setText(I18n.plural("quizEditor.errorCount", lastValidation.errors().size()));
            lastValidation.errors().forEach(errorModel::addElement);
            if (announce && !lastValidation.errors().isEmpty()) {
                Dialogs.scrollable(this, I18n.tr("quizEditor.validationTitle"), I18n.tr("quizEditor.validationHeading"),
                        String.join("\n", lastValidation.errors()));
            }
        }
    }

    private void autoFillTitle() {
        if (!titleField.getText().isBlank()) {
            return;
        }
        try {
            String title = Json.mapper().readTree(jsonArea.getText()).path("title").asText("");
            if (!title.isBlank()) {
                titleField.setText(title);
            }
        } catch (Exception ignored) {
            // Validation already passed; the title is simply absent.
        }
    }

    private void save() {
        if (titleField.getText().isBlank()) {
            Dialogs.error(this, I18n.tr("quizEditor.saveTitle"), I18n.tr("quizEditor.nameRequired"));
            return;
        }
        validate(false);
        if (lastValidation == null || !lastValidation.ok()) {
            Dialogs.error(this, I18n.tr("quizEditor.saveTitle"), I18n.tr("quizEditor.fixJson"));
            return;
        }

        String json;
        try {
            QuizJson parsed = QuizJson.fromNode(Json.mapper().readTree(jsonArea.getText()));
            json = parsed.withDefaults().toJson();
        } catch (Exception error) {
            Dialogs.error(this, I18n.tr("quizEditor.saveTitle"),
                    I18n.tr("quizEditor.jsonUnreadable", Dialogs.describe(error)));
            return;
        }

        SubjectItem subject = (SubjectItem) subjectCombo.getSelectedItem();
        String subjectId = subject == null || subject.id().isBlank() ? null : subject.id();
        List<String> groupIds = selectedGroupIds();
        saveButton.setEnabled(false);

        Tasks.run(I18n.tr("quizEditor.saveTitle"), () -> {
            QuizMutations mutations = new QuizMutations();
            if (editQuizId == null) {
                return mutations.create(ctx.user().id(), new QuizMutations.CreateInput(
                        titleField.getText().trim(),
                        descriptionField.getText().trim(),
                        subjectId,
                        json,
                        (String) feedbackCombo.getSelectedItem(),
                        publicBox.isSelected(),
                        accessCodeField.getText(),
                        groupIds,
                        null));
            }
            mutations.update(editQuizId, new QuizMutations.UpdateInput(
                    titleField.getText().trim(),
                    descriptionField.getText().trim(),
                    subjectId,
                    json,
                    (String) feedbackCombo.getSelectedItem(),
                    publicBox.isSelected(),
                    accessCodeField.getText(),
                    groupIds));
            return editQuizId;
        }, quizId -> {
            dispose();
            if (listener != null) {
                listener.onSaved(quizId);
            }
        }, error -> {
            saveButton.setEnabled(true);
            Dialogs.error(this, I18n.tr("quizEditor.saveTitle"), error);
        });
    }

    private List<String> selectedGroupIds() {
        List<String> ids = new ArrayList<>();
        for (GroupItem item : groupList.getSelectedValuesList()) {
            ids.add(item.id());
        }
        return ids;
    }

    private record Lookups(List<LookupDao.SubjectRow> subjects,
                           List<LookupDao.GroupTreeNode> groups) {
    }
}
