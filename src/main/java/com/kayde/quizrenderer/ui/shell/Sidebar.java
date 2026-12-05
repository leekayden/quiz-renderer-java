package com.kayde.quizrenderer.ui.shell;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.util.ColorFunctions;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.components.Icons;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.theme.Palette;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import com.kayde.quizrenderer.ui.theme.Typography;
import net.miginfocom.swing.MigLayout;

import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSeparator;
import javax.swing.JToggleButton;
import javax.swing.JToolBar;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.EnumMap;
import java.util.Map;

/**
 * Persistent left navigation: brand, sectioned destinations, and a compact
 * account/actions bar pinned at the foot.
 *
 * <p>Built once from {@link View} and never rebuilt, so the selected item and
 * the keyboard focus survive navigation.
 */
public final class Sidebar extends JPanel {

    private static final int PILL_ARC = 8;

    private final Map<View, JToggleButton> buttons = new EnumMap<>(View.class);
    private final ButtonGroup group = new ButtonGroup();
    private final JPanel navigation = new JPanel();

    public Sidebar(AppContext ctx,
                   Map<View, Action> navigationActions,
                   Action updateAction,
                   Action signOut) {
        super(new BorderLayout());
        setPreferredSize(new Dimension(232, 0));
        // The same component as the rule above the user info, so both lines
        // come out the same width on a scaled display. A painted one-pixel
        // border blurs to two physical pixels where a separator stays crisp.
        // It sits beside the whole sidebar: a side region of a border layout
        // stops above the bottom region, which left a gap beside the foot.
        add(new JSeparator(SwingConstants.VERTICAL), BorderLayout.EAST);

        JPanel content = new JPanel(new BorderLayout());
        content.add(buildBrand(), BorderLayout.NORTH);
        content.add(buildNavigation(navigationActions), BorderLayout.CENTER);
        content.add(buildFoot(ctx, navigationActions, updateAction, signOut), BorderLayout.SOUTH);
        add(content, BorderLayout.CENTER);
    }

    private JPanel buildBrand() {
        JPanel brand = new JPanel(new MigLayout("insets 14 16 10 12, wrap 1", "[grow]"));
        JLabel name = Labels.of(I18n.tr("app.title"), Typography.subtitle(), Palette.text());
        brand.add(name, "growx");
        return brand;
    }

    private JScrollPane buildNavigation(Map<View, Action> navigationActions) {
        navigation.setLayout(new BoxLayout(navigation, BoxLayout.Y_AXIS));
        navigation.setBorder(BorderFactory.createEmptyBorder(0, 14, 14, 10));

        View.Section lastSection = null;
        int shortcut = 0;
        for (View view : View.values()) {
            Action action = navigationActions.get(view);
            if (action == null || view.pinnedBottom()) {
                continue;
            }
            if (view.section() != lastSection) {
                navigation.add(sectionLabel(view.section().label()));
                lastSection = view.section();
            }
            shortcut++;
            navigation.add(navButton(view, action, shortcut));
            navigation.add(Box.createVerticalStrut(2));
        }

        JScrollPane scroll = new JScrollPane(navigation);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        return scroll;
    }

    /**
     * Compact footer using native FlatLaf components: a {@link JSeparator}
     * above a {@link JToolBar} containing a toolbar {@link JToggleButton} for
     * Account and native toolbar {@link JButton}s for updates and sign-out.
     */
    private JPanel buildFoot(AppContext ctx, Map<View, Action> navigationActions,
                             Action updateAction, Action signOut) {
        JPanel foot = new JPanel(new BorderLayout());
        foot.setOpaque(false);
        foot.add(new JSeparator(), BorderLayout.NORTH);

        JToolBar toolbar = new JToolBar();
        toolbar.setFloatable(false);
        toolbar.setOpaque(false);
        toolbar.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));

        Action accountAction = navigationActions.get(View.ACCOUNT);
        JToggleButton profile = buildProfileToggle(ctx, accountAction);
        group.add(profile);
        buttons.put(View.ACCOUNT, profile);
        toolbar.add(profile);

        if (updateAction != null || signOut != null) {
            toolbar.add(Box.createHorizontalStrut(4));
            toolbar.addSeparator();
            toolbar.add(Box.createHorizontalStrut(4));
        }
        if (updateAction != null) {
            toolbar.add(toolbarIconButton(updateAction, "refresh", I18n.tr("menu.help.updates")));
        }
        if (signOut != null) {
            toolbar.add(toolbarIconButton(signOut, "logout", I18n.tr("menu.file.signOut")));
        }

        foot.add(toolbar, BorderLayout.CENTER);
        return foot;
    }

    private static JToggleButton buildProfileToggle(AppContext ctx, Action accountAction) {
        JToggleButton profile = accountAction != null
                ? new JToggleButton(accountAction)
                : new JToggleButton();
        profile.setHideActionText(true);
        profile.setText(null);
        profile.setFocusable(false);
        profile.setHorizontalAlignment(SwingConstants.LEFT);
        profile.setMinimumSize(new Dimension(0, 36));
        profile.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        profile.setToolTipText(View.ACCOUNT.label());
        if (ThemeManager.usesCustomWindowDecorations()) {
            profile.putClientProperty(FlatClientProperties.BUTTON_TYPE,
                    FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON);
            profile.putClientProperty(FlatClientProperties.STYLE,
                    "selectedBackground: fade($Component.accentColor, 18%); "
                            + "selectedForeground: $Label.foreground");
        }

        String name = ctx.isLoggedIn() ? ctx.user().displayName() : I18n.tr("sidebar.guest");
        String role = ctx.isLoggedIn()
                ? (ctx.user().isAdmin()
                ? I18n.tr("sidebar.role.admin") : I18n.tr("sidebar.role.student"))
                : I18n.tr("sidebar.guestHint");

        profile.setLayout(new MigLayout("fillx, insets 4 6 4 6", "[][grow, fill]"));
        JLabel iconLabel = new JLabel(Icons.of(ctx.isLoggedIn() ? "account" : "user", 20));
        profile.add(iconLabel, "aligny center");

        JPanel labels = new JPanel(new MigLayout("fillx, insets 0, wrap 1, gapy 0", "[grow, fill]"));
        labels.setOpaque(false);
        JLabel nameLabel = Labels.of(name, Typography.smallBold(), Palette.text());
        JLabel roleLabel = Labels.small(role);
        if (ThemeManager.usesCustomWindowDecorations()) {
            nameLabel.putClientProperty(FlatClientProperties.STYLE, "foreground: $Label.foreground");
            roleLabel.putClientProperty(FlatClientProperties.STYLE,
                    "foreground: $Label.disabledForeground");
        }
        labels.add(nameLabel, "growx, wmin 0");
        labels.add(roleLabel, "growx, wmin 0");
        profile.add(labels, "growx, wmin 0, aligny center");
        return profile;
    }

    private static JButton toolbarIconButton(Action action, String iconName, String fallbackTooltip) {
        JButton button = new JButton(action);
        button.setHideActionText(true);
        button.setText(null);
        button.setIcon(Icons.small(iconName));
        button.setFocusable(false);
        if (ThemeManager.usesCustomWindowDecorations()) {
            button.putClientProperty(FlatClientProperties.BUTTON_TYPE,
                    FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON);
        }
        Object name = action.getValue(Action.NAME);
        Object desc = action.getValue(Action.SHORT_DESCRIPTION);
        button.setToolTipText(desc instanceof String s && !s.isBlank() ? s
                : name instanceof String n && !n.isBlank() ? n : fallbackTooltip);
        action.addPropertyChangeListener(evt -> {
            if (Action.NAME.equals(evt.getPropertyName())
                    || Action.SHORT_DESCRIPTION.equals(evt.getPropertyName())) {
                Object updatedDesc = action.getValue(Action.SHORT_DESCRIPTION);
                Object updatedName = action.getValue(Action.NAME);
                button.setToolTipText(updatedDesc instanceof String s && !s.isBlank() ? s
                        : updatedName instanceof String n && !n.isBlank() ? n : fallbackTooltip);
            }
        });
        return button;
    }

    private JToggleButton navButton(View view, Action action, int shortcut) {
        PillButton button = new PillButton(view, action);
        button.setAlignmentX(Component.LEFT_ALIGNMENT);
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        button.setPreferredSize(new Dimension(180, 34));
        button.setFont(Typography.derive(Typography.base(), Font.PLAIN,
                Typography.base().getSize2D()));
        // Only the first nine destinations have a working shortcut.
        button.setToolTipText(shortcut >= 1 && shortcut <= 9
                ? I18n.tr("sidebar.navShortcut", view.label(), shortcut)
                : view.label());
        group.add(button);
        buttons.put(view, button);
        return button;
    }

    private JLabel sectionLabel(String text) {
        JLabel label = Labels.of(text.toUpperCase(), Typography.groupLabel(),
                Palette.mutedText());
        label.setBorder(BorderFactory.createEmptyBorder(15, 8, 5, 0));
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    /** Highlights the destination that is currently on show. */
    public void setActive(View view) {
        if (view == null) {
            group.clearSelection();
        }
        for (Map.Entry<View, JToggleButton> entry : buttons.entrySet()) {
            entry.getValue().setSelected(entry.getKey() == view);
        }
    }

    /** Exposed for tests: the button bound to a destination. */
    public JToggleButton buttonFor(View view) {
        return buttons.get(view);
    }

    /**
     * A toggle button that paints itself as a rounded pill: accent-tinted when
     * selected, a faint wash on hover, plain text otherwise. FlatLaf's stock
     * toggle paints a grey box with an outline, which reads as a button rather
     * than a destination.
     */
    private static final class PillButton extends JToggleButton {

        private final Icon idle;
        private final Icon active;

        PillButton(View view, Action action) {
            super(action);
            this.idle = Icons.nav(view.icon(), Palette.tint(Palette.text(), 0.15f));
            this.active = Icons.nav(view.icon(), Palette.text());
            setIcon(idle);
            setIconTextGap(8);
            setHorizontalAlignment(SwingConstants.LEFT);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setBorder(BorderFactory.createEmptyBorder(0, 20, 0, 10));
            setForeground(Palette.text());
        }

        @Override
        public void setSelected(boolean selected) {
            super.setSelected(selected);
            setIcon(selected ? active : idle);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            int width = getWidth();
            int height = getHeight();
            if (isSelected()) {
                g.setColor(ColorFunctions.fade(Palette.accent(), 0.18f));
                g.fillRoundRect(0, 1, width - 1, height - 2, PILL_ARC, PILL_ARC);
            } else if (getModel().isRollover()) {
                g.setColor(ColorFunctions.fade(Palette.text(), 0.06f));
                g.fillRoundRect(0, 1, width - 1, height - 2, PILL_ARC, PILL_ARC);
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }
}
