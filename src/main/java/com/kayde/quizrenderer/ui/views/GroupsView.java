package com.kayde.quizrenderer.ui.views;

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
import java.util.List;

/**
 * Groups browser: a tree of groups/subgroups on the left, the selected
 * group's quizzes on the right (web: /groups + /quizzes?groupId=…).
 */
public class GroupsView extends JPanel implements MainFrame.Refreshable {

    private final MainFrame frame;
    private final AppContext ctx;
    private final LookupDao lookupDao = new LookupDao();
    private final QuizDao quizDao = new QuizDao();
    private final JTree tree = new JTree(new DefaultMutableTreeNode("Groups"));
    private final JPanel grid = new JPanel(new MigLayout("fillx, wrap 2, insets 0, gapy 10", "[grow][grow]"));
    private final JLabel gridTitle = Tasks.muted("Select a group");

    public GroupsView(MainFrame frame, AppContext ctx) {
        this.frame = frame;
        this.ctx = ctx;
        setLayout(new MigLayout("fill, insets 20", "[240!][grow]", "[][][grow]"));

        add(Tasks.heading("Groups", 18f), "span 2, wrap");
        add(Tasks.muted("Quizzes organised into groups and subgroups."), "span 2, wrap 10");

        tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        tree.setRootVisible(false);
        tree.addTreeSelectionListener(e -> {
            var node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
            if (node != null && node.getUserObject() instanceof GroupNode g) {
                loadGroup(g);
            }
        });
        JScrollPane treeScroll = new JScrollPane(tree);
        treeScroll.setPreferredSize(new Dimension(0, 0));
        add(treeScroll, "growy, spany 2");

        add(gridTitle, "growx, wrap 6");
        JScrollPane gridScroll = new JScrollPane(grid);
        gridScroll.setBorder(BorderFactory.createEmptyBorder());
        gridScroll.setPreferredSize(new Dimension(0, 0));
        gridScroll.getVerticalScrollBar().setUnitIncrement(20);
        add(gridScroll, "grow, pushy");
    }

    private record GroupNode(LookupDao.GroupRow row) {
        @Override
        public String toString() {
            return row.name() + " (" + row.quizCount() + ")";
        }
    }

    @Override
    public void refresh() {
        Tasks.run("Groups", lookupDao::groupTree, nodes -> {
            DefaultMutableTreeNode root = new DefaultMutableTreeNode("Groups");
            buildTree(nodes, root);
            ((DefaultTreeModel) tree.getModel()).setRoot(root);
            expandAll(tree, 0, tree.getRowCount());
            if (tree.getRowCount() > 0) {
                tree.setSelectionRow(0);
            }
        }, err -> gridTitle.setText("Could not load groups: " + err.getMessage()));
    }

    private void buildTree(List<LookupDao.GroupTreeNode> nodes, DefaultMutableTreeNode root) {
        // Nodes arrive flattened with depth; rebuild hierarchy.
        java.util.Deque<DefaultMutableTreeNode> stack = new java.util.ArrayDeque<>();
        stack.push(root);
        for (LookupDao.GroupTreeNode n : nodes) {
            DefaultMutableTreeNode node = new DefaultMutableTreeNode(new GroupNode(n.group()));
            while (stack.size() > n.depth() + 1) {
                stack.pop();
            }
            stack.peek().add(node);
            stack.push(node);
        }
    }

    private static void expandAll(JTree tree, int start, int count) {
        for (int i = start; i < count; i++) {
            tree.expandRow(i);
        }
    }

    private void loadGroup(GroupNode g) {
        gridTitle.setText(g.row().name() + " — " + g.row().quizCount()
                + (g.row().quizCount() == 1 ? " quiz" : " quizzes"));
        grid.removeAll();
        grid.add(Tasks.muted("Loading…"));
        grid.revalidate();

        boolean guest = !ctx.isLoggedIn();
        Tasks.run("Group quizzes", () -> quizDao.page(new QuizDao.Filters(
                        null, g.row().id(), null, QuizDao.Status.ACTIVE, 1, 60, guest)),
                page -> {
                    grid.removeAll();
                    if (page.rows().isEmpty()) {
                        grid.add(Tasks.muted("No active quizzes in this group."));
                    } else {
                        for (QuizDao.QuizRow q : page.rows()) {
                            grid.add(new QuizCard(q, frame::openQuizDetail), "growx, height 150!");
                        }
                    }
                    grid.revalidate();
                    grid.repaint();
                },
                err -> {
                    grid.removeAll();
                    grid.add(Tasks.muted("Could not load quizzes: " + err.getMessage()));
                    grid.revalidate();
                });
    }
}
