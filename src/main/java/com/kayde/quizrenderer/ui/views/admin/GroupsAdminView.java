package com.kayde.quizrenderer.ui.views.admin;

import com.kayde.quizrenderer.core.api.AdminDaos;
import com.kayde.quizrenderer.core.api.LookupDao;
import com.kayde.quizrenderer.core.api.QuizDao;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.Refreshable;
import com.kayde.quizrenderer.ui.UiMetrics;
import com.kayde.quizrenderer.ui.components.Buttons;
import com.kayde.quizrenderer.ui.components.Dialogs;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.shell.Navigator;
import com.kayde.quizrenderer.ui.theme.Palette;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.SpinnerNumberModel;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreeSelectionModel;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Admin: group hierarchy CRUD and quiz membership. */
public final class GroupsAdminView extends JPanel implements Refreshable {

    private final Navigator navigator;
    private final AdminDaos admin = new AdminDaos();
    private final LookupDao lookups = new LookupDao();
    private final QuizDao quizzes = new QuizDao();

    private final JTree tree = new JTree(new DefaultMutableTreeNode("Groups"));
    private final JPanel members = Panels.column();
    private final JLabel membersTitle = Labels.heading(I18n.tr("admin.groups.select"));
    private final JLabel summary = Labels.description(" ");
    private final JButton edit = new JButton(I18n.tr("common.edit"));
    private final JButton delete = new JButton(I18n.tr("common.delete"));

    public GroupsAdminView(Navigator navigator, AppContext ctx) {
        super(new MigLayout("fill, insets " + UiMetrics.PAGE_INSET + ", wrap 1", "[grow]"));
        this.navigator = navigator;

        JButton add = Buttons.primary(I18n.tr("admin.groups.new"), () -> groupDialog(null));
        add(Panels.header(I18n.tr("admin.groups.title"),
                I18n.tr("admin.groups.description"), Panels.actions(add)), "growx");

        configureTree();
        edit.setEnabled(false);
        delete.setEnabled(false);
        edit.addActionListener(e -> {
            NodeData selected = selectedNode();
            if (selected != null) {
                groupDialog(selected.row());
            }
        });
        delete.addActionListener(e -> deleteSelected());

        JPanel treeSide = new JPanel(new MigLayout("fill, wrap 1, insets 0", "[grow][]"));
        treeSide.add(Panels.bordered(Panels.scroll(tree)), "grow, pushy");
        treeSide.add(Panels.actions(edit, delete), "growx, gaptop 6");

        JPanel membersSide = new JPanel(new MigLayout("fill, wrap 1, insets 0", "[grow]"));
        membersSide.add(membersTitle, "growx");
        membersSide.add(Panels.scroll(members), "grow, pushy");

        JPanel split = new JPanel(new MigLayout("fill, insets 0",
                "[300!]" + UiMetrics.SECTION_GAP + "[grow]", "[grow]"));
        split.add(treeSide, "grow");
        split.add(membersSide, "grow");
        add(summary, "growx, gaptop " + UiMetrics.CONTROL_GAP);
        add(split, "grow, pushy, gaptop " + UiMetrics.CONTROL_GAP);
    }

    private void configureTree() {
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        tree.getAccessibleContext().setAccessibleName(I18n.tr("admin.groups.treeName"));
        tree.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
                        "clearSelection");
        tree.getActionMap().put("clearSelection", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                tree.clearSelection();
            }
        });
        tree.addTreeSelectionListener(e -> {
            NodeData node = selectedNode();
            edit.setEnabled(node != null);
            delete.setEnabled(node != null);
            if (node != null) {
                loadMembers(node.row());
            } else {
                Panels.clear(members);
                membersTitle.setText(I18n.tr("admin.groups.select"));
            }
        });
    }

    @Override
    public void refresh() {
        summary.setText(I18n.tr("admin.groups.loading"));
        Tasks.run("Groups", lookups::groupTree, nodes -> {
            DefaultMutableTreeNode root = new DefaultMutableTreeNode("Groups");
            Deque<DefaultMutableTreeNode> stack = new ArrayDeque<>();
            stack.push(root);
            for (LookupDao.GroupTreeNode node : nodes) {
                DefaultMutableTreeNode swingNode =
                        new DefaultMutableTreeNode(new NodeData(node.group(), node.depth()));
                while (stack.size() > node.depth() + 1) {
                    stack.pop();
                }
                stack.peek().add(swingNode);
                stack.push(swingNode);
            }
            ((DefaultTreeModel) tree.getModel()).setRoot(root);
            for (int i = 0; i < tree.getRowCount(); i++) {
                tree.expandRow(i);
            }
            summary.setText(I18n.plural("admin.groups.count", nodes.size()));
        }, error -> {
            summary.setText(I18n.tr("admin.groups.loadFailed"));
            Dialogs.error(navigator.window(), I18n.tr("admin.groups.title"), error);
        });
    }

    private NodeData selectedNode() {
        Object selected = tree.getLastSelectedPathComponent();
        if (selected instanceof DefaultMutableTreeNode node
                && node.getUserObject() instanceof NodeData data) {
            return data;
        }
        return null;
    }

    private void groupDialog(LookupDao.GroupRow existing) {
        JTextField name = new JTextField(existing == null ? "" : existing.name(), 22);
        JTextField description = new JTextField(existing == null ? ""
                : existing.description() == null ? "" : existing.description(), 26);
        JComboBox<ParentOption> parent = new JComboBox<>();
        parent.addItem(new ParentOption(I18n.tr("admin.groups.parent.topLevel"), null));

        List<LookupDao.GroupTreeNode> nodes;
        try {
            nodes = lookups.groupTree();
        } catch (Exception error) {
            Dialogs.error(navigator.window(), I18n.tr("admin.groups.title"), error);
            return;
        }
        Set<String> excluded = new HashSet<>();
        if (existing != null) {
            excluded.add(existing.id());
            for (LookupDao.GroupTreeNode node : nodes) {
                if (excluded.contains(node.group().parentId())) {
                    excluded.add(node.group().id());
                }
            }
        }
        for (LookupDao.GroupTreeNode node : nodes) {
            if (!excluded.contains(node.group().id())) {
                parent.addItem(new ParentOption("    ".repeat(node.depth())
                        + node.group().name(), node.group().id()));
            }
        }
        if (existing != null && existing.parentId() != null) {
            for (int i = 0; i < parent.getItemCount(); i++) {
                if (existing.parentId().equals(parent.getItemAt(i).id())) {
                    parent.setSelectedIndex(i);
                    break;
                }
            }
        }
        JSpinner sortOrder = new JSpinner(new SpinnerNumberModel(
                existing == null ? 0 : existing.sortOrder(), 0, 999, 1));

        JPanel form = new JPanel(new MigLayout("insets 10, wrap 2", "[][grow]"));
        addRow(form, I18n.tr("admin.groups.field.name"), name);
        addRow(form, I18n.tr("admin.groups.field.description"), description);
        addRow(form, I18n.tr("admin.groups.field.parent"), parent);
        addRow(form, I18n.tr("admin.groups.field.sortOrder"), sortOrder);

        JOptionPane pane = new JOptionPane(form, JOptionPane.PLAIN_MESSAGE,
                JOptionPane.OK_CANCEL_OPTION);
        pane.createDialog(navigator.window(), existing == null ? I18n.tr("admin.groups.new")
                : I18n.tr("admin.groups.edit")).setVisible(true);
        if (!(pane.getValue() instanceof Integer choice) || choice != JOptionPane.OK_OPTION) {
            return;
        }
        if (name.getText().isBlank()) {
            Dialogs.error(navigator.window(), I18n.tr("admin.groups.save.title"),
                    I18n.tr("admin.groups.nameRequired"));
            return;
        }
        ParentOption parentValue = (ParentOption) parent.getSelectedItem();
        String parentId = parentValue == null ? null : parentValue.id();
        int order = (Integer) sortOrder.getValue();
        String cleanName = name.getText().trim();
        String cleanDescription = description.getText().trim();
        Tasks.run("Save group", () -> {
            if (existing == null) {
                admin.createGroup(cleanName, cleanDescription, parentId, order);
            } else {
                admin.updateGroup(existing.id(), cleanName, cleanDescription, parentId, order);
            }
            return true;
        }, done -> refresh(),
                error -> Dialogs.error(navigator.window(), I18n.tr("admin.groups.save.title"), error));
    }

    private void deleteSelected() {
        NodeData node = selectedNode();
        if (node == null) {
            return;
        }
        boolean confirmed = Dialogs.confirmDestructive(navigator.window(),
                I18n.tr("admin.groups.delete.title"),
                I18n.tr("admin.groups.delete.confirm", node.row().name()),
                I18n.tr("common.delete"));
        if (!confirmed) {
            return;
        }
        Tasks.run("Delete group", () -> {
            admin.deleteGroup(node.row().id());
            return true;
        }, done -> {
            Panels.clear(members);
            membersTitle.setText(I18n.tr("admin.groups.select"));
            refresh();
        }, error -> Dialogs.error(navigator.window(), I18n.tr("admin.groups.delete.title"), error));
    }

    private void loadMembers(LookupDao.GroupRow group) {
        membersTitle.setText(I18n.tr("admin.groups.members.title", group.name()));
        Panels.clear(members);
        members.add(Labels.muted(I18n.tr("common.loading")));

        Tasks.run("Group quizzes", () -> new MemberData(admin.groupQuizzes(group.id()),
                        quizzes.page(new QuizDao.Filters(null, null, null,
                                QuizDao.Status.ACTIVE, 1, 200, false))),
                data -> {
                    if (isSelected(group)) {
                        renderMembers(group, data);
                    }
                },
                error -> {
                    if (isSelected(group)) {
                        Panels.clear(members);
                        members.add(Dialogs.inlineError(I18n.tr("admin.groups.members.loadFailed",
                                Dialogs.describe(error))));
                    }
                });
    }

    private boolean isSelected(LookupDao.GroupRow group) {
        NodeData node = selectedNode();
        return node != null && node.row().id().equals(group.id());
    }

    private void renderMembers(LookupDao.GroupRow group, MemberData data) {
        Panels.clear(members);
        List<AdminDaos.GroupQuizRow> rows = data.members();
        List<String> memberIds = rows.stream().map(AdminDaos.GroupQuizRow::quizId).toList();

        JComboBox<QuizOption> picker = new JComboBox<>();
        for (QuizDao.QuizRow quiz : data.available().rows()) {
            if (!memberIds.contains(quiz.id())) {
                picker.addItem(new QuizOption(quiz.title(), quiz.id()));
            }
        }
        picker.setEnabled(picker.getItemCount() > 0);

        JButton add = Buttons.secondary(I18n.tr("admin.groups.members.add"), () -> {
            QuizOption option = (QuizOption) picker.getSelectedItem();
            if (option == null) {
                return;
            }
            Tasks.run("Add quiz to group", () -> {
                admin.addQuizToGroup(group.id(), option.id(), 0);
                return true;
            }, done -> loadMembers(group),
                    error -> Dialogs.error(navigator.window(), I18n.tr("admin.groups.members.add"), error));
        });
        add.setEnabled(picker.getItemCount() > 0);

        JPanel addRow = new JPanel(new MigLayout("insets 0 0 6 0", "[grow]6[]"));
        addRow.add(picker, "growx");
        addRow.add(add);
        members.add(addRow, "growx");

        if (rows.isEmpty()) {
            members.add(Labels.muted(I18n.tr("admin.groups.members.empty")));
            return;
        }
        for (AdminDaos.GroupQuizRow row : rows) {
            JPanel line = new JPanel(new MigLayout("fillx, insets 6 8", "[grow][]"));
            line.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Palette.border()));
            line.add(Labels.body(row.archived()
                    ? I18n.tr("admin.groups.members.archivedQuiz", row.title()) : row.title()));
            line.add(Buttons.flat(I18n.tr("admin.groups.members.remove"), () -> Tasks.run("Remove from group", () -> {
                admin.removeQuizFromGroup(group.id(), row.quizId());
                return true;
            }, done -> loadMembers(group),
                    error -> Dialogs.error(navigator.window(), I18n.tr("admin.groups.members.remove"), error))));
            members.add(line, "growx");
        }
        members.revalidate();
        members.repaint();
    }

    private void addRow(JPanel form, String label, JComponent field) {
        JLabel caption = new JLabel(label);
        caption.setLabelFor(field);
        form.add(caption);
        form.add(field, "growx, wrap");
    }

    private record NodeData(LookupDao.GroupRow row, int depth) {
        @Override
        public String toString() {
            return "    ".repeat(Math.max(0, depth)) + row.name()
                    + " (" + row.quizCount() + ")";
        }
    }

    private record ParentOption(String label, String id) {
        @Override
        public String toString() {
            return label;
        }
    }

    private record QuizOption(String label, String id) {
        @Override
        public String toString() {
            return label;
        }
    }

    private record MemberData(List<AdminDaos.GroupQuizRow> members, QuizDao.Page available) {
    }
}
