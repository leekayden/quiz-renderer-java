package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.db.LookupDao;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;

/** Hierarchical group browser with a native tree and a dedicated details pane. */
public class GroupsView extends JPanel implements MainFrame.Refreshable {

    private final MainFrame frame;
    private final AppContext ctx;
    private final LookupDao lookupDao = new LookupDao();
    private final JLabel summary = Tasks.muted(" ");
    private final JLabel selectedName = Tasks.heading("Select a group", 16f);
    private final JLabel description = Tasks.muted("Choose a group to view its details.");
    private final JLabel quizCount = Tasks.muted(" ");
    private final DefaultMutableTreeNode root = new DefaultMutableTreeNode("Groups");
    private final DefaultTreeModel treeModel = new DefaultTreeModel(root);
    private final JTree tree = new JTree(treeModel);
    private final JButton browseButton = new JButton("Browse group quizzes");

    public GroupsView(MainFrame frame, AppContext ctx) {
        this.frame = frame;
        this.ctx = ctx;
        setLayout(new MigLayout("fill, insets 24, wrap 1", "[grow]"));

        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setOpaque(false);
        JPanel heading = new JPanel(new MigLayout("insets 0, wrap 1", "[grow]"));
        heading.setOpaque(false);
        heading.add(Tasks.heading("Quiz groups", 20f), "growx");
        heading.add(Tasks.muted("Browse the curriculum hierarchy and open a group's quizzes."),
                "growx");
        header.add(heading, BorderLayout.CENTER);
        if (ctx.isLoggedIn() && ctx.user().isAdmin()) {
            JButton manage = new JButton("Manage groups");
            manage.addActionListener(e -> frame.showView(MainFrame.View.ADMIN_GROUPS));
            header.add(manage, BorderLayout.EAST);
        }

        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.setRowHeight(26);
        tree.getAccessibleContext().setAccessibleName("Quiz group hierarchy");
        tree.getAccessibleContext().setAccessibleDescription(
                "Select a group to view its description and quiz count.");
        tree.setCellRenderer(new DefaultTreeCellRenderer() {
            @Override
            public Component getTreeCellRendererComponent(JTree source, Object value,
                                                          boolean selected, boolean expanded,
                                                          boolean leaf, int row, boolean focus) {
                super.getTreeCellRendererComponent(source, value, selected, expanded,
                        leaf, row, focus);
                Object userObject = ((DefaultMutableTreeNode) value).getUserObject();
                if (userObject instanceof LookupDao.GroupRow group) {
                    setText(group.name() + "  (" + group.quizCount() + ")");
                }
                return this;
            }
        });
        tree.addTreeSelectionListener(e -> updateDetails());
        tree.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    browseSelected();
                }
            }
        });
        tree.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke("ENTER"), "browseSelectedGroup");
        tree.getActionMap().put("browseSelectedGroup", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                browseSelected();
            }
        });

        JScrollPane treeScroll = new JScrollPane(tree);
        treeScroll.setBorder(BorderFactory.createLineBorder(
                UIManager.getColor("Component.borderColor")));
        JPanel details = new JPanel(new MigLayout("fillx, wrap 1, insets 16", "[grow]"));
        details.setBorder(BorderFactory.createLineBorder(
                UIManager.getColor("Component.borderColor")));
        description.setVerticalAlignment(SwingConstants.TOP);
        browseButton.setEnabled(false);
        browseButton.addActionListener(e -> browseSelected());
        details.add(selectedName, "growx");
        details.add(quizCount, "growx, gaptop 6");
        details.add(description, "growx, pushy, gaptop 12");
        details.add(browseButton, "alignx left, gaptop 12");

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, treeScroll, details);
        split.setResizeWeight(0.42);
        split.setDividerLocation(360);
        split.setContinuousLayout(true);
        split.setBorder(BorderFactory.createEmptyBorder());
        add(header, "growx");
        add(summary, "growx, gaptop 12");
        add(split, "grow, pushy, gaptop 8");
    }

    @Override
    public void refresh() {
        summary.setText("Loading groups…");
        summary.setForeground(Tasks.muted(" ").getForeground());
        selectedName.setText("Loading groups…");
        quizCount.setText(" ");
        description.setText("Loading group details…");
        browseButton.setEnabled(false);
        tree.clearSelection();
        root.removeAllChildren();
        treeModel.reload();
        Tasks.run("Groups", lookupDao::groupTree, nodes -> render(nodes),
                err -> showError("Could not load groups: " + err.getMessage()));
    }

    private void render(List<LookupDao.GroupTreeNode> nodes) {
        root.removeAllChildren();
        java.util.Map<String, DefaultMutableTreeNode> nodesById = new java.util.LinkedHashMap<>();
        for (LookupDao.GroupTreeNode n : nodes) {
            DefaultMutableTreeNode node = new DefaultMutableTreeNode(n.group());
            if (n.group().parentId() == null) {
                root.add(node);
            } else {
                DefaultMutableTreeNode parent = nodesById.get(n.group().parentId());
                if (parent == null) continue;
                parent.add(node);
            }
            nodesById.put(n.group().id(), node);
        }
        treeModel.reload();
        summary.setForeground(Tasks.muted(" ").getForeground());
        summary.setText(nodes.size() + (nodes.size() == 1 ? " group" : " groups"));
        if (nodes.isEmpty()) {
            selectedName.setText("No groups defined");
            quizCount.setText(" ");
            description.setText("Groups will appear here when they are available.");
        } else {
            for (int row = 0; row < tree.getRowCount(); row++) {
                tree.expandRow(row);
            }
            tree.setSelectionRow(0);
        }
    }

    private void updateDetails() {
        Object selected = tree.getLastSelectedPathComponent();
        if (!(selected instanceof DefaultMutableTreeNode node)
                || !(node.getUserObject() instanceof LookupDao.GroupRow group)) {
            browseButton.setEnabled(false);
            return;
        }
        selectedName.setText(group.name());
        quizCount.setText(group.quizCount() + (group.quizCount() == 1
                ? " quiz" : " quizzes"));
        description.setText(group.description() == null || group.description().isBlank()
                ? "No description provided." : group.description());
        browseButton.setEnabled(true);
    }

    private void browseSelected() {
        Object selected = tree.getLastSelectedPathComponent();
        if (selected instanceof DefaultMutableTreeNode node
                && node.getUserObject() instanceof LookupDao.GroupRow group) {
            frame.showQuizzesFiltered(null, group.id());
        }
    }

    private void showError(String message) {
        root.removeAllChildren();
        treeModel.reload();
        summary.setText(message);
        summary.setForeground(ThemeManager.danger());
        selectedName.setText("Groups unavailable");
        quizCount.setText(" ");
        description.setText("Check the connection and try again.");
        browseButton.setEnabled(false);
    }
}
