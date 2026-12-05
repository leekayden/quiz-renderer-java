package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.api.LookupDao;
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
import com.kayde.quizrenderer.ui.shell.View;
import com.kayde.quizrenderer.ui.theme.Palette;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Curriculum hierarchy with a detail pane for the selected group. */
public final class GroupsView extends JPanel implements Refreshable {

    private final Navigator navigator;
    private final LookupDao lookups = new LookupDao();
    private final JLabel summary = Labels.description(" ");
    private final JLabel selectedName = Labels.subtitle(I18n.tr("groups.select"));
    private final JLabel quizCount = Labels.small(" ");
    private final JLabel description = Labels.muted(I18n.tr("groups.selectHint"));
    private final DefaultMutableTreeNode root = new DefaultMutableTreeNode("Groups");
    private final DefaultTreeModel treeModel = new DefaultTreeModel(root);
    private final JTree tree = new JTree(treeModel);
    private final JButton browse = Buttons.secondary(I18n.tr("groups.browse"), this::browseSelected);
    private final CardLayout treeCards = new CardLayout();
    private final JPanel treePane = new JPanel(treeCards);
    private final JLabel treeMessage = Labels.muted(" ");

    public GroupsView(Navigator navigator, AppContext ctx) {
        super(new MigLayout("fill, insets " + UiMetrics.PAGE_INSET + ", wrap 1", "[grow]"));
        this.navigator = navigator;

        JComponent manage = null;
        if (ctx.isLoggedIn() && ctx.user().isAdmin()) {
            manage = Buttons.secondary(I18n.tr("groups.manage"),
                    () -> navigator.show(View.ADMIN_GROUPS));
        }
        add(Panels.header(I18n.tr("groups.title"),
                I18n.tr("groups.description"),
                manage == null ? null : Panels.actions(manage)), "growx");

        configureTree();
        browse.setEnabled(false);

        JPanel details = new JPanel(new MigLayout("fillx, wrap 1, insets 16", "[grow]"));
        details.setBorder(BorderFactory.createLineBorder(Palette.border()));
        description.setVerticalAlignment(JLabel.TOP);
        details.add(selectedName, "growx");
        details.add(quizCount, "growx, gaptop 4");
        details.add(description, "growx, pushy, gaptop 12");
        details.add(browse, "alignx left, gaptop 12");

        treeMessage.setHorizontalAlignment(SwingConstants.CENTER);
        JPanel placeholder = new JPanel(new MigLayout("fill, insets 24", "[grow]"));
        placeholder.add(treeMessage, "alignx center, aligny center");
        treePane.add(Panels.scroll(tree), "tree");
        treePane.add(placeholder, "message");

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
                Panels.bordered(treePane), details);
        split.setResizeWeight(0.42);
        split.setDividerLocation(360);
        split.setContinuousLayout(true);
        split.setBorder(BorderFactory.createEmptyBorder());

        add(summary, "growx, gaptop " + UiMetrics.CONTROL_GAP);
        add(split, "grow, pushy, gaptop " + UiMetrics.CONTROL_GAP);
    }

    private void configureTree() {
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.setRowHeight(Math.round(
                com.kayde.quizrenderer.ui.theme.Typography.base().getSize2D() + 14f));
        tree.getAccessibleContext().setAccessibleName(I18n.tr("groups.treeName"));
        tree.getAccessibleContext().setAccessibleDescription(
                I18n.tr("groups.treeHint"));
        tree.setCellRenderer(new DefaultTreeCellRenderer() {
            @Override
            public Component getTreeCellRendererComponent(JTree source, Object value,
                                                          boolean selected, boolean expanded,
                                                          boolean leaf, int row, boolean focus) {
                super.getTreeCellRendererComponent(source, value, selected, expanded,
                        leaf, row, focus);
                if (value instanceof DefaultMutableTreeNode node
                        && node.getUserObject() instanceof LookupDao.GroupRow group) {
                    setText(I18n.tr("groups.node", group.name(), group.quizCount()));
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
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "browseGroup");
        tree.getActionMap().put("browseGroup", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                browseSelected();
            }
        });
        tree.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "clearSelection");
        tree.getActionMap().put("clearSelection", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                tree.clearSelection();
            }
        });
    }

    @Override
    public void refresh() {
        summary.setText(I18n.tr("groups.loading"));
        treeCards.show(treePane, "tree");
        selectedName.setText(I18n.tr("groups.loading"));
        quizCount.setText(" ");
        description.setText(I18n.tr("groups.loadingDetails"));
        browse.setEnabled(false);
        root.removeAllChildren();
        treeModel.reload();

        Tasks.run("Groups", lookups::groupTree, this::render,
                error -> {
                    root.removeAllChildren();
                    treeModel.reload();
                    summary.setForeground(Palette.mutedText());
                    summary.setText(" ");
                    treeMessage.setForeground(Palette.danger());
                    treeMessage.setText(I18n.tr("groups.loadError",
                            Dialogs.describe(error)));
                    treeCards.show(treePane, "message");
                    selectedName.setText(I18n.tr("groups.unavailable"));
                    description.setText(I18n.tr("groups.retryHint"));
                    browse.setEnabled(false);
                });
    }

    private void render(List<LookupDao.GroupTreeNode> nodes) {
        if (nodes.isEmpty()) {
            treeMessage.setForeground(Palette.mutedText());
            treeMessage.setText(I18n.tr("groups.empty"));
            treeCards.show(treePane, "message");
        } else {
            treeCards.show(treePane, "tree");
        }
        root.removeAllChildren();
        Map<String, DefaultMutableTreeNode> byId = new LinkedHashMap<>();
        for (LookupDao.GroupTreeNode node : nodes) {
            DefaultMutableTreeNode swingNode = new DefaultMutableTreeNode(node.group());
            if (node.group().parentId() == null) {
                root.add(swingNode);
            } else {
                DefaultMutableTreeNode parent = byId.get(node.group().parentId());
                if (parent == null) {
                    continue;
                }
                parent.add(swingNode);
            }
            byId.put(node.group().id(), swingNode);
        }
        treeModel.reload();
        summary.setForeground(Palette.mutedText());
        summary.setText(I18n.plural("groups.count", nodes.size()));

        if (nodes.isEmpty()) {
            selectedName.setText(I18n.tr("groups.noneDefined"));
            quizCount.setText(" ");
            description.setText(I18n.tr("groups.appearHint"));
            return;
        }
        for (int row = 0; row < tree.getRowCount(); row++) {
            tree.expandRow(row);
        }
        tree.setSelectionRow(0);
    }

    private void updateDetails() {
        LookupDao.GroupRow group = selectedGroup();
        if (group == null) {
            browse.setEnabled(false);
            return;
        }
        selectedName.setText(group.name());
        quizCount.setText(I18n.plural("quizzes.count", group.quizCount()));
        description.setText(group.description() == null || group.description().isBlank()
                ? I18n.tr("groups.noDescription") : group.description());
        browse.setEnabled(true);
    }

    private LookupDao.GroupRow selectedGroup() {
        Object selected = tree.getLastSelectedPathComponent();
        if (selected instanceof DefaultMutableTreeNode node
                && node.getUserObject() instanceof LookupDao.GroupRow group) {
            return group;
        }
        return null;
    }

    private void browseSelected() {
        LookupDao.GroupRow group = selectedGroup();
        if (group != null) {
            navigator.showQuizzesFiltered(null, group.id());
        }
    }
}
