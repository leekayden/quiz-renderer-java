package com.kayde.quizrenderer.ui.components;

import com.formdev.flatlaf.FlatClientProperties;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.core.util.Translit;
import com.kayde.quizrenderer.ui.theme.Palette;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;
import java.util.function.Consumer;

/**
 * Foreign-language input helper (web parity): type romanized text, watch it
 * convert live, insert — or tap palette characters directly. Russian and
 * Japanese (romaji → hiragana).
 */
public final class VirtualKeyboardPanel extends JPanel {

    public enum Language { RUSSIAN("Русский (privet → привет)"), JAPANESE("日本語 (ohayou → おはよう)");

        final String label;

        Language(String label) {
            this.label = label;
        }
    }

    private Language language = Language.RUSSIAN;
    private final JTextField draft = new JTextField(18);
    private final JLabel converted = new JLabel(" ");
    private final JPanel palettePanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 2));
    private final Consumer<String> onInsert;

    public VirtualKeyboardPanel(Consumer<String> onInsert) {
        this.onInsert = onInsert;
        setLayout(new MigLayout("fillx, wrap 1, insets 8", "[grow]"));
        if (ThemeManager.usesCustomWindowDecorations()) {
            putClientProperty(FlatClientProperties.STYLE,
                    "background: darken($Panel.background, 2%); "
                            + "border: 1,1,1,1, $Component.borderColor, 1, 8");
            draft.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT,
                    I18n.tr("virtualKeyboard.placeholder"));
        } else {
            setBorder(BorderFactory.createLineBorder(Palette.border()));
        }

        JPanel top = new JPanel(new MigLayout("insets 0", "[][grow][]"));
        JComboBox<Language> langBox = new JComboBox<>(Language.values());
        langBox.addActionListener(e -> {
            language = (Language) langBox.getSelectedItem();
            rebuildPalette();
            convert();
        });
        top.add(langBox);
        top.add(draft, "growx");
        JButton insert = new JButton(I18n.tr("virtualKeyboard.insert"));
        insert.addActionListener(e -> insertNow());
        top.add(insert);
        add(top, "growx");

        draft.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                convert();
            }

            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                convert();
            }

            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                convert();
            }
        });
        draft.addActionListener(e -> insertNow());
        converted.setFont(converted.getFont().deriveFont(Font.BOLD));
        add(converted, "growx");

        palettePanel.setOpaque(false);
        add(palettePanel, "growx");
        rebuildPalette();
    }

    private void convert() {
        String text = draft.getText();
        String result = switch (language) {
            case RUSSIAN -> Translit.toRussian(text);
            case JAPANESE -> Translit.toJapanese(text);
        };
        converted.setText(result.isBlank() ? " " : result);
    }

    private void insertNow() {
        String result = switch (language) {
            case RUSSIAN -> Translit.toRussian(draft.getText());
            case JAPANESE -> Translit.toJapanese(draft.getText());
        };
        if (!result.isBlank()) {
            onInsert.accept(result);
            draft.setText("");
        }
    }

    private void rebuildPalette() {
        palettePanel.removeAll();
        java.util.List<String> palette = language == Language.RUSSIAN
                ? Translit.RUSSIAN_PALETTE : Translit.JAPANESE_PALETTE;
        for (String ch : palette) {
            JButton b = new JButton(ch);
            b.setMargin(new Insets(1, 5, 1, 5));
            b.setFont(b.getFont().deriveFont(11f));
            if (ThemeManager.usesCustomWindowDecorations()) {
                b.putClientProperty(FlatClientProperties.BUTTON_TYPE,
                        FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON);
            }
            b.addActionListener(e -> onInsert.accept(ch));
            palettePanel.add(b);
        }
        palettePanel.revalidate();
        palettePanel.repaint();
    }
}
