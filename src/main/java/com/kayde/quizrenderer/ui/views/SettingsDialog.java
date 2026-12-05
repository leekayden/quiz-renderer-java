package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.components.Buttons;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.shell.Navigator;
import com.kayde.quizrenderer.ui.shell.View;
import com.kayde.quizrenderer.ui.theme.Palette;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSeparator;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.ToolTipManager;
import javax.swing.UIManager;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.util.Objects;

/**
 * Modal Settings dialog styled after desktop Options dialogs (left category
 * navigation rail, right scrollable preference sections with header banners,
 * and bottom OK / Cancel confirmation bar). Changes remain staged until the
 * user confirms with OK.
 */
public final class SettingsDialog extends JDialog {

    public enum Category {
        GENERAL("settings.category.general", "settings.header.general"),
        APPEARANCE("settings.category.appearance", "settings.header.appearance"),
        LANGUAGE("settings.category.language", "settings.header.language");

        private final String labelKey;
        private final String headerKey;

        Category(String labelKey, String headerKey) {
            this.labelKey = labelKey;
            this.headerKey = headerKey;
        }

        public String label() {
            return I18n.tr(labelKey);
        }

        public String header() {
            return I18n.tr(headerKey);
        }

        @Override
        public String toString() {
            return label();
        }
    }

    private final AppContext ctx;
    private final Navigator navigator;

    private final JList<Category> categoryList;
    private final JLabel headerLabel;
    private final CardLayout pageCards = new CardLayout();
    private final JPanel pageContainer = new JPanel(pageCards);

    private final JComboBox<StartupItem> startupCombo = new JComboBox<>();
    private final JCheckBox autoUpdateCheck = new JCheckBox(I18n.tr("settings.startup.updates"));
    private final JCheckBox showTooltips = new JCheckBox(I18n.tr("settings.tooltips"));
    private final JComboBox<ThemeItem> themeCombo = new JComboBox<>();
    private final JComboBox<LanguageItem> languageCombo = new JComboBox<>();

    private final JButton okButton;
    private final JButton cancelButton;
    private boolean confirmed;

    private SettingsDialog(Window owner, AppContext ctx, Navigator navigator) {
        super(owner, I18n.tr("settings.title"), ModalityType.APPLICATION_MODAL);
        this.ctx = ctx;
        this.navigator = navigator;

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(640, 420));
        setSize(720, 460);

        this.categoryList = buildCategoryList();
        this.headerLabel = Labels.bold(Category.GENERAL.header());
        this.okButton = Buttons.primary(I18n.tr("common.ok"), this::confirm);
        this.cancelButton = Buttons.secondary(I18n.tr("common.cancel"), this::cancel);

        setLayout(new BorderLayout());
        add(buildBody(), BorderLayout.CENTER);
        add(buildFooter(), BorderLayout.SOUTH);

        installEscape();
        Buttons.makeDefault(getRootPane(), okButton);
        syncFromState();
        categoryList.setSelectedValue(Category.GENERAL, true);
        setLocationRelativeTo(owner);
    }

    /** Creates an unshown modal Settings dialog (useful for unit tests and embedding). */
    public static SettingsDialog create(Window owner, AppContext ctx, Navigator navigator) {
        return new SettingsDialog(owner, ctx, navigator);
    }

    /** Opens the modal Settings dialog centered on {@code owner}. */
    public static void open(Window owner, AppContext ctx, Navigator navigator) {
        SettingsDialog dialog = create(owner, ctx, navigator);
        dialog.setVisible(true);
    }

    /** Refreshes staged controls from the live configuration and active state. */
    public void syncFromState() {
        reloadStartupOptions();
        selectStartupCode(ctx.config.startupView());
        autoUpdateCheck.setSelected(ctx.config.checkUpdatesOnStart());
        showTooltips.setSelected(ctx.config.tooltipsEnabled());

        themeCombo.setModel(new DefaultComboBoxModel<>(new ThemeItem[]{
                new ThemeItem(ThemeManager.Theme.LIGHT),
                new ThemeItem(ThemeManager.Theme.DARK),
                new ThemeItem(ThemeManager.Theme.WINDOWS)
        }));
        selectTheme(ThemeManager.currentTheme());

        languageCombo.setModel(new DefaultComboBoxModel<>(new LanguageItem[]{
                new LanguageItem(I18n.Language.ENGLISH),
                new LanguageItem(I18n.Language.CHINESE_SIMPLIFIED),
                new LanguageItem(I18n.Language.RUSSIAN),
                new LanguageItem(I18n.Language.JAPANESE)
        }));
        selectLanguage(I18n.language());
    }

    /** Applies staged settings and closes the dialog. */
    public void confirm() {
        confirmed = true;

        StartupItem startup = (StartupItem) startupCombo.getSelectedItem();
        if (startup != null) {
            ctx.config.setStartupView(startup.code());
        }
        ctx.config.setCheckUpdatesOnStart(autoUpdateCheck.isSelected());
        ctx.config.setTooltipsEnabled(showTooltips.isSelected());
        applyTooltipSetting(ctx.config);

        LanguageItem selectedLang = (LanguageItem) languageCombo.getSelectedItem();
        ThemeItem selectedTheme = (ThemeItem) themeCombo.getSelectedItem();

        boolean languageChanged = selectedLang != null && selectedLang.language() != I18n.language();
        boolean themeChanged = selectedTheme != null && selectedTheme.theme() != ThemeManager.currentTheme();

        dispose();

        // Apply language before theme so if both trigger a window rebuild,
        // the queued frame opens once with both the new locale and theme.
        if (languageChanged && navigator != null) {
            navigator.applyLanguage(selectedLang.language());
        }
        if (themeChanged && navigator != null) {
            navigator.applyTheme(selectedTheme.theme());
        }
    }

    /** Discards staged edits and closes the dialog. */
    public void cancel() {
        confirmed = false;
        dispose();
    }

    public boolean isConfirmed() {
        return confirmed;
    }

    public Category selectedCategory() {
        return categoryList.getSelectedValue();
    }

    public void selectCategory(Category category) {
        categoryList.setSelectedValue(category, true);
    }

    JComboBox<StartupItem> startupCombo() {
        return startupCombo;
    }

    JCheckBox autoUpdateCheck() {
        return autoUpdateCheck;
    }

    JCheckBox showTooltips() {
        return showTooltips;
    }

    /** One switch for every tooltip in the app. */
    public static void applyTooltipSetting(AppConfig config) {
        ToolTipManager.sharedInstance().setEnabled(config.tooltipsEnabled());
    }

    JComboBox<ThemeItem> themeCombo() {
        return themeCombo;
    }

    JComboBox<LanguageItem> languageCombo() {
        return languageCombo;
    }

    JButton okButton() {
        return okButton;
    }

    JButton cancelButton() {
        return cancelButton;
    }

    private JPanel buildBody() {
        JPanel body = new JPanel(new BorderLayout());

        JPanel rail = new JPanel(new BorderLayout());
        rail.setPreferredSize(new Dimension(176, 0));
        rail.setBackground(railBackground());
        rail.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Palette.border()));
        categoryList.setBackground(railBackground());
        rail.add(categoryList, BorderLayout.CENTER);

        pageContainer.setOpaque(false);
        pageContainer.add(wrapPage(buildGeneralPage()), Category.GENERAL.name());
        pageContainer.add(wrapPage(buildAppearancePage()), Category.APPEARANCE.name());
        pageContainer.add(wrapPage(buildLanguagePage()), Category.LANGUAGE.name());

        JPanel right = new JPanel(new MigLayout("fill, insets 14 18 12 18", "[grow, fill]", "[]8[]12[grow, fill]"));
        right.setOpaque(false);
        right.add(headerLabel, "growx, wrap");
        right.add(new JSeparator(), "growx, wrap");
        right.add(pageContainer, "grow");

        body.add(rail, BorderLayout.WEST);
        body.add(right, BorderLayout.CENTER);
        return body;
    }

    private JList<Category> buildCategoryList() {
        JList<Category> list = new JList<>(Category.values());
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFixedCellHeight(34);
        list.setBorder(BorderFactory.createEmptyBorder(8, 0, 8, 0));
        list.setCellRenderer(new CategoryRenderer());
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                Category chosen = list.getSelectedValue();
                if (chosen != null) {
                    headerLabel.setText(chosen.header());
                    pageCards.show(pageContainer, chosen.name());
                }
            }
        });
        return list;
    }

    private JPanel buildGeneralPage() {
        JPanel page = new JPanel(new MigLayout("fillx, wrap 1, insets 0 0 8 0", "[grow, fill]", "[]8[]4[]10[]"));
        page.setOpaque(false);
        page.add(sectionBanner(I18n.tr("settings.section.startup")), "growx");

        JPanel form = new JPanel(new MigLayout("fillx, wrap 1, insets 4 12 4 12", "[grow, fill]", "[]4[]4[]12[]"));
        form.setOpaque(false);
        form.add(Labels.bold(I18n.tr("settings.startup.page")), "growx");
        form.add(startupCombo, "wmax 380, growx");
        form.add(Labels.small(I18n.tr("settings.startup.pageHint")), "growx");
        autoUpdateCheck.setOpaque(false);
        form.add(autoUpdateCheck, "growx");
        showTooltips.setOpaque(false);
        form.add(showTooltips, "growx");
        form.add(Labels.small(I18n.tr("settings.tooltips.hint")), "growx");
        page.add(form, "growx");
        return page;
    }

    private JPanel buildAppearancePage() {
        JPanel page = new JPanel(new MigLayout("fillx, wrap 1, insets 0 0 8 0", "[grow, fill]", "[]8[]"));
        page.setOpaque(false);
        page.add(sectionBanner(I18n.tr("settings.section.appearance")), "growx");

        JPanel form = new JPanel(new MigLayout("fillx, wrap 1, insets 4 12 4 12", "[grow, fill]", "[]4[]4[]"));
        form.setOpaque(false);
        form.add(Labels.bold(I18n.tr("settings.theme.label")), "growx");
        form.add(themeCombo, "wmax 300, growx");
        form.add(Labels.small(I18n.tr("settings.theme.hint")), "growx");

        page.add(form, "growx");
        return page;
    }

    private JPanel buildLanguagePage() {
        JPanel page = new JPanel(new MigLayout("fillx, wrap 1, insets 0 0 8 0", "[grow, fill]", "[]8[]"));
        page.setOpaque(false);
        page.add(sectionBanner(I18n.tr("settings.section.language")), "growx");

        JPanel form = new JPanel(new MigLayout("fillx, wrap 1, insets 4 12 4 12", "[grow, fill]", "[]4[]4[]"));
        form.setOpaque(false);
        form.add(Labels.bold(I18n.tr("settings.language.label")), "growx");
        form.add(languageCombo, "wmax 300, growx");
        form.add(Labels.small(I18n.tr("settings.language.hint")), "growx");

        page.add(form, "growx");
        return page;
    }

    /** Full-width shaded section header bar matching Word Options sections. */
    private JComponent sectionBanner(String title) {
        JPanel banner = new JPanel(new BorderLayout());
        banner.setBackground(sectionBannerBackground());
        banner.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
        JLabel label = Labels.bold(title);
        banner.add(label, BorderLayout.WEST);
        return banner;
    }

    private JScrollPane wrapPage(JPanel page) {
        JScrollPane scroll = Panels.pageScroll(page);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setViewportBorder(BorderFactory.createEmptyBorder());
        return scroll;
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Palette.border()),
                BorderFactory.createEmptyBorder(10, 16, 10, 16)));
        footer.add(Panels.actions(okButton, cancelButton), BorderLayout.EAST);
        return footer;
    }

    private void reloadStartupOptions() {
        DefaultComboBoxModel<StartupItem> model = new DefaultComboBoxModel<>();
        model.addElement(new StartupItem(AppConfig.STARTUP_DEFAULT, I18n.tr("settings.startup.defaultOption")));
        if (navigator != null) {
            for (View view : navigator.availableViews()) {
                model.addElement(new StartupItem(view.name(), view.label()));
            }
        }
        startupCombo.setModel(model);
    }

    private void selectStartupCode(String code) {
        for (int i = 0; i < startupCombo.getItemCount(); i++) {
            StartupItem item = startupCombo.getItemAt(i);
            if (item != null && Objects.equals(item.code(), code)) {
                startupCombo.setSelectedIndex(i);
                return;
            }
        }
        if (startupCombo.getItemCount() > 0) {
            startupCombo.setSelectedIndex(0);
        }
    }

    private void selectTheme(ThemeManager.Theme theme) {
        for (int i = 0; i < themeCombo.getItemCount(); i++) {
            ThemeItem item = themeCombo.getItemAt(i);
            if (item != null && item.theme() == theme) {
                themeCombo.setSelectedIndex(i);
                return;
            }
        }
    }

    private void selectLanguage(I18n.Language language) {
        for (int i = 0; i < languageCombo.getItemCount(); i++) {
            LanguageItem item = languageCombo.getItemAt(i);
            if (item != null && item.language() == language) {
                languageCombo.setSelectedIndex(i);
                return;
            }
        }
    }

    private void installEscape() {
        getRootPane().registerKeyboardAction(
                e -> cancel(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    private static Color railBackground() {
        Color sidebar = UIManager.getColor("TableHeader.background");
        return sidebar != null ? sidebar : Palette.surface();
    }

    private static Color sectionBannerBackground() {
        Color header = UIManager.getColor("TableHeader.background");
        return header != null ? header : Palette.surface();
    }

    private static final class CategoryRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                      boolean isSelected, boolean cellHasFocus) {
            JLabel label = (JLabel) super.getListCellRendererComponent(
                    list, value, index, isSelected, cellHasFocus);
            if (value instanceof Category category) {
                label.setText(category.label());
            }
            if (isSelected) {
                Color selectedBg = UIManager.getColor("List.selectionInactiveBackground");
                if (selectedBg == null) {
                    selectedBg = Palette.surface();
                }
                label.setBackground(selectedBg);
                label.setForeground(Palette.text());
                label.setFont(label.getFont().deriveFont(Font.BOLD));
                label.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 3, 0, 0, Palette.accent()),
                        BorderFactory.createEmptyBorder(0, 11, 0, 12)));
            } else {
                label.setBackground(railBackground());
                label.setForeground(Palette.text());
                label.setFont(label.getFont().deriveFont(Font.PLAIN));
                label.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 12));
            }
            label.setOpaque(true);
            return label;
        }
    }

    public record StartupItem(String code, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    public record ThemeItem(ThemeManager.Theme theme) {
        @Override
        public String toString() {
            return switch (theme) {
                case LIGHT -> I18n.tr("settings.theme.light");
                case DARK -> I18n.tr("settings.theme.dark");
                case WINDOWS -> I18n.tr("settings.theme.windows");
            };
        }
    }

    public record LanguageItem(I18n.Language language) {
        @Override
        public String toString() {
            return language.displayName();
        }
    }
}
