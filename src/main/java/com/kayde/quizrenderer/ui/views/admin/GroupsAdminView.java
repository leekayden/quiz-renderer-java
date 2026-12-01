package com.kayde.quizrenderer.ui.views.admin;

import com.kayde.quizrenderer.core.db.AdminDaos;
import com.kayde.quizrenderer.core.db.LookupDao;
import com.kayde.quizrenderer.core.db.QuizDao;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.components.Tasks;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreeSelectionModel;
import java.awt.*;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Admin: group tree CRUD + membership management (web /admin/groups parity).
 * Left: the hierarchy with add/edit/delete; right: selected group's quizzes
 * with an add-quiz picker and per-quiz remove.
 */
public class GroupsAdminView extends JPanel implements MainFrame.Refreshable {

    private final AdminDaos admin = new AdminDaos();
    private final LookupDao lookup = new LookupDao();
    private final QuizDao quizDao = new QuizDao();
    private final JTree tree = new JTree(new DefaultMutableTreeNode("Groups"));
    private final JPanel membersPanel = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));
    private final JLabel membersTitle = Tasks.muted("Select a group");

    public GroupsAdminView(MainFrame frame, AppContext ctx) {
        setLayout(new MigLayout("fill, insets 20", "[280!][grow]", "[][][grow]"));

        JPanel header = new JPanel(new MigLayout("insets 0", "[grow][]"));
        header.add(Tasks.heading("Groups", 18f));
        JButton add = new JButton("New Group");
        add.addActionListener(e -> groupDialog(null));
        header.add(add);
        add(header, "span 2, wrap");
        add(Tasks.muted("Organise quizzes into groups and subgroups."), "span 2, wrap 10");

        tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        tree.setRootVisible(false);
        JButton edit = new JButton("Edit");
        JButton delete = new JButton("Delete");
        edit.setEnabled(false);
        delete.setEnabled(false);
        edit.addActionListener(e -> {
            var node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
            if (node != null && node.getUserObject() instanceof NodeData n) groupDialog(n.row());
        });
        delete.addActionListener(e -> {
            var node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
            if (node == null || !(node.getUserObject() instanceof NodeData n)) return;
            int ok = JOptionPane.showConfirmDialog(this,
                    "Delete group \"" + n.row().name() + "\"? Assignments to it are removed too.",
                    "Delete", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
            if (ok != JOptionPane.OK_OPTION) return;
            Tasks.run("Delete group", () -> {
                admin.deleteGroup(n.row().id());
                return true;
            }, success -> refresh(),
                    err -> JOptionPane.showMessageDialog(this, err.getMessage()));
        });
        JPanel treeButtons = new JPanel(new MigLayout("insets 0", "[]8[]"));
        treeButtons.add(edit);
        treeButtons.add(delete);
        JPanel treeSide = new JPanel(new MigLayout("fill, wrap 1, insets 0", "[grow][]"));
        JScrollPane treeScroll = new JScrollPane(tree);
        treeScroll.setPreferredSize(new Dimension(0, 0));
        treeSide.add(treeScroll, "grow, pushy");
        treeSide.add(treeButtons);
        tree.addTreeSelectionListener(e -> {
            boolean selected = tree.getLastSelectedPathComponent() instanceof DefaultMutableTreeNode n
                    && n.getUserObject() instanceof NodeData;
            edit.setEnabled(selected);
            delete.setEnabled(selected);
            if (selected) {
                loadMembers();
            } else {
                membersTitle.setText("Select a group");
                membersPanel.removeAll();
                membersPanel.revalidate();
                membersPanel.repaint();
            }
        });
        add(treeSide, "growy");

        add(membersTitle, "growx, wrap 6");
        JScrollPane scroll = new JScrollPane(membersPanel);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setPreferredSize(new Dimension(0, 0));
        add(scroll, "grow, pushy");
    }

    private record NodeData(LookupDao.GroupRow row, int depth) {
        @Override
        public String toString() {
            return "    ".repeat(depth) + row.name() + " (" + row.quizCount() + ")";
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

    @Override
    public void refresh() {
        Tasks.run("Groups", lookup::groupTree, nodes -> {
            DefaultMutableTreeNode root = new DefaultMutableTreeNode("Groups");
            java.util.Deque<DefaultMutableTreeNode> stack = new java.util.ArrayDeque<>();
            stack.push(root);
            for (LookupDao.GroupTreeNode n : nodes) {
                DefaultMutableTreeNode node = new DefaultMutableTreeNode(
                        new NodeData(n.group(), n.depth()));
                while (stack.size() > n.depth() + 1) stack.pop();
                stack.peek().add(node);
                stack.push(node);
            }
            ((DefaultTreeModel) tree.getModel()).setRoot(root);
            for (int i = 0; i < tree.getRowCount(); i++) tree.expandRow(i);
        }, err -> JOptionPane.showMessageDialog(this, err.getMessage()));
    }

    private void groupDialog(LookupDao.GroupRow existing) {
        JTextField name = new JTextField(existing == null ? "" : existing.name(), 20);
        JTextField description = new JTextField(existing == null ? ""
                : (existing.description() == null ? "" : existing.description()), 22);
        JComboBox<ParentOption> parent = new JComboBox<>();
        parent.addItem(new ParentOption("(top-level group)", null));
        List<LookupDao.GroupTreeNode> groupNodes;
        try {
            groupNodes = lookup.groupTree();
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, e.getMessage());
            return;
        }
        Set<String> excluded = new HashSet<>();
        if (existing != null) {
            excluded.add(existing.id());
            for (LookupDao.GroupTreeNode n : groupNodes) {
                if (excluded.contains(n.group().parentId())) excluded.add(n.group().id());
            }
        }
        for (LookupDao.GroupTreeNode n : groupNodes) {
            if (!excluded.contains(n.group().id())) {
                parent.addItem(new ParentOption(
                        "    ".repeat(n.depth()) + n.group().name(), n.group().id()));
            }
        }
        if (existing != null && existing.parentId() != null) {
            for (int i = 0; i < parent.getItemCount(); i++) {
                ParentOption item = parent.getItemAt(i);
                if (existing.parentId().equals(item.id())) {
                    parent.setSelectedIndex(i);
                    break;
                }
            }
        }
        SpinnerNumberModel sortOrder = new SpinnerNumberModel(existing == null ? 0 : existing.sortOrder(), 0, 999, 1);

        JPanel panel = new JPanel(new MigLayout("wrap 2", "[][grow]"));
        panel.add(new JLabel("Name:"));
        panel.add(name);
        panel.add(new JLabel("Description:"));
        panel.add(description);
        panel.add(new JLabel("Parent:"));
        panel.add(parent);
        panel.add(new JLabel("Sort order:"));
        panel.add(new JSpinner(sortOrder));
        int ok = JOptionPane.showConfirmDialog(this, panel,
                existing == null ? "New Group" : "Edit Group",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (ok != JOptionPane.OK_OPTION || name.getText().isBlank()) return;

        ParentOption parentValue = (ParentOption) parent.getSelectedItem();
        String parentId = parentValue == null ? null : parentValue.id();
        int order = (Integer) sortOrder.getValue();
        String trimmedName = name.getText().trim();

        Tasks.run("Save group", () -> {
            if (existing == null) {
                admin.createGroup(trimmedName, description.getText(), parentId, order);
            } else {
                admin.updateGroup(existing.id(), trimmedName, description.getText(), parentId, order);
            }
            return true;
        }, success -> refresh(),
                err -> JOptionPane.showMessageDialog(this, err.getMessage(), "Save", JOptionPane.ERROR_MESSAGE));
    }

    private void loadMembers() {
        var node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
        if (!(node.getUserObject() instanceof NodeData n)) return;
        LookupDao.GroupRow group = n.row();
        membersTitle.setText(group.name() + " — quizzes in this group");
        membersPanel.removeAll();
        membersPanel.add(Tasks.muted("Loading…"));
        membersPanel.revalidate();

        Tasks.run("Group quizzes", () -> new Object[]{admin.groupQuizzes(group.id()),
                quizDao.page(new QuizDao.Filters(null, null, null, QuizDao.Status.ACTIVE, 1, 200, false))},
                data -> {
                    @SuppressWarnings("unchecked")
                    List<AdminDaos.GroupQuizRow> members = (List<AdminDaos.GroupQuizRow>) data[0];
                    QuizDao.Page available = (QuizDao.Page) data[1];
                    if (isSelectedGroup(group.id())) renderMembers(group, members, available);
                }, err -> {
                    if (isSelectedGroup(group.id())) {
                        JOptionPane.showMessageDialog(this, err.getMessage());
                    }
                });
    }

    private boolean isSelectedGroup(String groupId) {
        Object selected = tree.getLastSelectedPathComponent();
        return selected instanceof DefaultMutableTreeNode node
                && node.getUserObject() instanceof NodeData data
                && data.row().id().equals(groupId);
    }

    private void renderMembers(LookupDao.GroupRow group, List<AdminDaos.GroupQuizRow> members,
                               QuizDao.Page available) {
        membersPanel.removeAll();

        JPanel addRow = new JPanel(new MigLayout("insets 0 0 8 0", "[grow][]"));
        JComboBox<QuizOption> picker = new JComboBox<>();
        var memberIds = members.stream().map(AdminDaos.GroupQuizRow::quizId).toList();
        for (QuizDao.QuizRow q : available.rows()) {
            if (!memberIds.contains(q.id())) picker.addItem(new QuizOption(q.title(), q.id()));
        }
        picker.setEnabled(picker.getItemCount() > 0);
        JButton add = new JButton("Add to group");
        add.setEnabled(picker.getItemCount() > 0);
        add.addActionListener(e -> {
            QuizOption value = (QuizOption) picker.getSelectedItem();
            if (value == null) return;
            String quizId = value.id();
            Tasks.run("Add membership", () -> {
                admin.addQuizToGroup(group.id(), quizId, 0);
                return true;
            }, success -> loadMembers(),
                    err -> JOptionPane.showMessageDialog(this, err.getMessage()));
        });
        addRow.add(picker, "growx");
        addRow.add(add);
        membersPanel.add(addRow, "growx, wrap 8");

        if (members.isEmpty()) {
            membersPanel.add(Tasks.muted("No quizzes in this group yet."));
        }
        for (AdminDaos.GroupQuizRow m : members) {
            JPanel row = new JPanel(new MigLayout("fillx, insets 6 10", "[grow][]"));
            row.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0,
                    UIManager.getColor("Component.borderColor")));
            row.add(new JLabel(m.title() + (m.archived() ? "  (archived)" : "")));
            JButton remove = new JButton("Remove");
            remove.addActionListener(e -> Tasks.run("Remove membership", () -> {
                admin.removeQuizFromGroup(group.id(), m.quizId());
                return true;
            }, success -> loadMembers(),
                    err -> JOptionPane.showMessageDialog(this, err.getMessage())));
            row.add(remove);
            membersPanel.add(row, "growx");
        }
        membersPanel.revalidate();
        membersPanel.repaint();
    }
}
