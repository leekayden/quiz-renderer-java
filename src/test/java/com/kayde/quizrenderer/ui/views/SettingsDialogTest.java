package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.shell.Navigator;
import com.kayde.quizrenderer.ui.shell.View;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import javax.swing.ToolTipManager;
import java.awt.Dialog;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class SettingsDialogTest {

    private String savedStartup;
    private boolean savedUpdates;
    private boolean savedTooltips;
    private String savedTheme;
    private String savedLanguage;
    private AppConfig config;

    @AfterEach
    void restoreConfig() {
        if (config != null) {
            config.setStartupView(savedStartup);
            config.setCheckUpdatesOnStart(savedUpdates);
            config.setTooltipsEnabled(savedTooltips);
            ToolTipManager.sharedInstance().setEnabled(false);
            config.setTheme(savedTheme);
            config.setLanguage(savedLanguage);
        }
        I18n.setLanguage(I18n.Language.ENGLISH);
        ThemeManager.applyTheme(ThemeManager.Theme.LIGHT);
    }

    @Test
    void categoriesAndStagedCancelDiscardChanges() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        config = AppConfig.load();
        savedStartup = config.startupView();
        savedUpdates = config.checkUpdatesOnStart();
        savedTooltips = config.tooltipsEnabled();
        ToolTipManager.sharedInstance().setEnabled(savedTooltips);
        savedTheme = config.theme();
        savedLanguage = config.language();

        AppContext ctx = AppContext.init(config);
        RecordingNavigator navigator = new RecordingNavigator();

        SwingUtilities.invokeAndWait(() -> {
            SettingsDialog dialog = SettingsDialog.create(null, ctx, navigator);
            try {
                assertThat(dialog.getModalityType()).isEqualTo(Dialog.ModalityType.APPLICATION_MODAL);
                assertThat(dialog.getRootPane().getDefaultButton()).isSameAs(dialog.okButton());
                assertThat(dialog.selectedCategory()).isEqualTo(SettingsDialog.Category.GENERAL);

                dialog.selectCategory(SettingsDialog.Category.APPEARANCE);
                assertThat(dialog.selectedCategory()).isEqualTo(SettingsDialog.Category.APPEARANCE);

                dialog.selectCategory(SettingsDialog.Category.LANGUAGE);
                assertThat(dialog.selectedCategory()).isEqualTo(SettingsDialog.Category.LANGUAGE);

                // Stage edits across all tabs then cancel.
                dialog.autoUpdateCheck().setSelected(!savedUpdates);
                dialog.showTooltips().setSelected(true);
                dialog.themeCombo().setSelectedIndex(1);
                dialog.languageCombo().setSelectedIndex(2);
                dialog.cancelButton().doClick();

                assertThat(dialog.isConfirmed()).isFalse();
                assertThat(config.checkUpdatesOnStart()).isEqualTo(savedUpdates);
                assertThat(config.tooltipsEnabled()).isEqualTo(savedTooltips);
                assertThat(ToolTipManager.sharedInstance().isEnabled()).isFalse();
                assertThat(navigator.appliedTheme.get()).isNull();
                assertThat(navigator.appliedLanguage.get()).isNull();
            } finally {
                dialog.dispose();
            }
        });
    }

    @Test
    void confirmAppliesStagedStartupThemeAndLanguage() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        config = AppConfig.load();
        savedStartup = config.startupView();
        savedUpdates = config.checkUpdatesOnStart();
        savedTooltips = config.tooltipsEnabled();
        ToolTipManager.sharedInstance().setEnabled(savedTooltips);
        savedTheme = config.theme();
        savedLanguage = config.language();

        config.setStartupView(AppConfig.STARTUP_DEFAULT);
        config.setCheckUpdatesOnStart(true);
        config.setTooltipsEnabled(false);
        ToolTipManager.sharedInstance().setEnabled(false);
        I18n.setLanguage(I18n.Language.ENGLISH);
        ThemeManager.applyTheme(ThemeManager.Theme.LIGHT);

        AppContext ctx = AppContext.init(config);
        RecordingNavigator navigator = new RecordingNavigator();

        SwingUtilities.invokeAndWait(() -> {
            SettingsDialog dialog = SettingsDialog.create(null, ctx, navigator);
            try {
                // Pick Quizzes startup screen, disable updates, select Dark theme, select Japanese.
                for (int i = 0; i < dialog.startupCombo().getItemCount(); i++) {
                    SettingsDialog.StartupItem item = dialog.startupCombo().getItemAt(i);
                    if (View.QUIZZES.name().equals(item.code())) {
                        dialog.startupCombo().setSelectedIndex(i);
                        break;
                    }
                }
                dialog.autoUpdateCheck().setSelected(false);
                dialog.showTooltips().setSelected(true);

                for (int i = 0; i < dialog.themeCombo().getItemCount(); i++) {
                    if (dialog.themeCombo().getItemAt(i).theme() == ThemeManager.Theme.DARK) {
                        dialog.themeCombo().setSelectedIndex(i);
                        break;
                    }
                }
                for (int i = 0; i < dialog.languageCombo().getItemCount(); i++) {
                    if (dialog.languageCombo().getItemAt(i).language() == I18n.Language.JAPANESE) {
                        dialog.languageCombo().setSelectedIndex(i);
                        break;
                    }
                }

                dialog.okButton().doClick();

                assertThat(dialog.isConfirmed()).isTrue();
                assertThat(config.startupView()).isEqualTo(View.QUIZZES.name());
                assertThat(config.checkUpdatesOnStart()).isFalse();
                assertThat(config.tooltipsEnabled()).isTrue();
                assertThat(ToolTipManager.sharedInstance().isEnabled()).isTrue();
                assertThat(navigator.appliedTheme.get()).isEqualTo(ThemeManager.Theme.DARK);
                assertThat(navigator.appliedLanguage.get()).isEqualTo(I18n.Language.JAPANESE);
            } finally {
                dialog.dispose();
            }
        });
    }

    private static final class RecordingNavigator implements Navigator {
        final AtomicReference<ThemeManager.Theme> appliedTheme = new AtomicReference<>();
        final AtomicReference<I18n.Language> appliedLanguage = new AtomicReference<>();

        @Override
        public void show(View view) {
        }

        @Override
        public void openQuizDetail(String quizId) {
        }

        @Override
        public void openAttemptReview(String attemptId) {
        }

        @Override
        public void openSettings() {
        }

        @Override
        public void showQuizzesFiltered(String subjectId, String groupId) {
        }

        @Override
        public void refresh() {
        }

        @Override
        public void status(String message) {
        }

        @Override
        public void signIn() {
        }

        @Override
        public void applyTheme(ThemeManager.Theme theme) {
            appliedTheme.set(theme);
        }

        @Override
        public void applyLanguage(I18n.Language language) {
            appliedLanguage.set(language);
        }

        @Override
        public List<View> availableViews() {
            return List.of(View.QUIZZES, View.GENERATOR);
        }

        @Override
        public Window window() {
            return null;
        }
    }
}
