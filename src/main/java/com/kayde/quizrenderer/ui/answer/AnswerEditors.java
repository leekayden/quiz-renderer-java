package com.kayde.quizrenderer.ui.answer;

import com.kayde.quizrenderer.core.quiz.QOption;
import com.kayde.quizrenderer.core.quiz.Question;
import com.kayde.quizrenderer.ui.components.MarkdownPane;
import com.kayde.quizrenderer.ui.components.VirtualKeyboardPanel;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The seven answer editors. Each edits one draft response and reports it to
 * the attempt frame through {@link #onResponse}. Responses use the same
 * shapes as the web app: String / Boolean / List&lt;String&gt; / Map.
 */
public final class AnswerEditors {

    private AnswerEditors() {}

    /** Factory dispatching on question type. */
    public static JComponent create(Question q, Object existing, Consumer<Object> onResponse) {
        return switch (q.type()) {
            case Question.TYPE_SINGLE -> single(q, str(existing), onResponse);
            case Question.TYPE_MULTIPLE -> multiple(q, list(existing), onResponse);
            case Question.TYPE_TRUE_FALSE -> trueFalse(bool(existing), onResponse);
            case Question.TYPE_SHORT_ANSWER -> shortAnswer(str(existing), onResponse, false);
            case Question.TYPE_ORDERING -> ordering(q, list(existing), onResponse);
            case Question.TYPE_FILL_BLANK -> fillBlank(q, list(existing), onResponse);
            case Question.TYPE_MATCHING -> matching(q, map(existing), onResponse);
            default -> new JLabel("Unsupported question type: " + q.type());
        };
    }

    // ── single ───────────────────────────────────────────────────────────

    private static JComponent single(Question q, String selected, Consumer<Object> onResponse) {
        JPanel panel = new JPanel(new MigLayout("insets 0, wrap 1, gapy 4"));
        panel.setOpaque(false);
        ButtonGroup group = new ButtonGroup();
        for (QOption opt : orEmpty(q.options())) {
            JRadioButton b = new JRadioButton();
            b.setOpaque(false);
            b.getAccessibleContext().setAccessibleName(MarkdownPane.plainText(opt.label()));
            group.add(b);
            MarkdownPane label = new MarkdownPane(true);
            label.setFont(label.getFont().deriveFont(12f));
            label.setMarkdown(opt.label());
            label.setFocusable(false);
            label.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            JPanel row = optionRow(b, label);
            if (opt.id().equals(selected)) b.setSelected(true);
            b.addActionListener(e -> onResponse.accept(opt.id()));
            // Clicking the text selects the radio too.
            label.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    b.doClick();
                }
            });
            panel.add(row, "growx");
        }
        return panel;
    }

    // ── multiple ─────────────────────────────────────────────────────────

    private static JComponent multiple(Question q, List<String> selected, Consumer<Object> onResponse) {
        JPanel panel = new JPanel(new MigLayout("insets 0, wrap 1, gapy 4"));
        panel.setOpaque(false);
        List<JCheckBox> boxes = new ArrayList<>();
        for (QOption opt : orEmpty(q.options())) {
            JCheckBox b = new JCheckBox();
            b.setOpaque(false);
            b.getAccessibleContext().setAccessibleName(MarkdownPane.plainText(opt.label()));
            if (selected.contains(opt.id())) b.setSelected(true);
            MarkdownPane label = new MarkdownPane(true);
            label.setFont(label.getFont().deriveFont(12f));
            label.setMarkdown(opt.label());
            label.setFocusable(false);
            label.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            JPanel row = optionRow(b, label);
            label.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    b.setSelected(!b.isSelected());
                    fireMultiple(boxes, q, onResponse);
                }
            });
            b.addActionListener(e -> fireMultiple(boxes, q, onResponse));
            boxes.add(b);
            b.putClientProperty("optId", opt.id());
            panel.add(row, "growx");
        }
        return panel;
    }

    private static void fireMultiple(List<JCheckBox> boxes, Question q, Consumer<Object> onResponse) {
        List<String> ids = new ArrayList<>();
        for (JCheckBox b : boxes) {
            if (b.isSelected()) ids.add((String) b.getClientProperty("optId"));
        }
        onResponse.accept(ids);
    }

    // ── true / false ─────────────────────────────────────────────────────

    private static JComponent trueFalse(Boolean selected, Consumer<Object> onResponse) {
        JPanel panel = new JPanel(new MigLayout("insets 0", "[]16[]"));
        panel.setOpaque(false);
        JRadioButton trueB = new JRadioButton("True");
        JRadioButton falseB = new JRadioButton("False");
        trueB.setOpaque(false);
        falseB.setOpaque(false);
        ButtonGroup group = new ButtonGroup();
        group.add(trueB);
        group.add(falseB);
        if (Boolean.TRUE.equals(selected)) trueB.setSelected(true);
        if (Boolean.FALSE.equals(selected)) falseB.setSelected(true);
        trueB.addActionListener(e -> onResponse.accept(Boolean.TRUE));
        falseB.addActionListener(e -> onResponse.accept(Boolean.FALSE));
        panel.add(trueB);
        panel.add(falseB);
        return panel;
    }

    // ── short answer (+ virtual keyboard) ────────────────────────────────

    public static JComponent shortAnswer(String existing, Consumer<Object> onResponse, boolean withKeyboard) {
        JPanel panel = new JPanel(new MigLayout("insets 0, wrap 1", "[grow]"));
        panel.setOpaque(false);
        JTextField field = new JTextField(existing == null ? "" : existing, 30);
        field.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                onResponse.accept(field.getText());
            }

            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                onResponse.accept(field.getText());
            }

            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                onResponse.accept(field.getText());
            }
        });
        panel.add(field, "growx, wrap 2");
        if (withKeyboard) {
            VirtualKeyboardPanel vk = new VirtualKeyboardPanel(text -> {
                int pos = field.getCaretPosition();
                try {
                    field.getDocument().insertString(Math.min(pos, field.getDocument().getLength()),
                            text, null);
                } catch (javax.swing.text.BadLocationException ignored) {
                }
                field.setCaretPosition(Math.min(pos + text.length(), field.getDocument().getLength()));
                field.requestFocusInWindow();
            });
            panel.add(vk, "growx");
        }
        return panel;
    }

    // ── ordering ─────────────────────────────────────────────────────────

    private static JComponent ordering(Question q, List<String> current, Consumer<Object> onResponse) {
        // Present items in their stored (or authored) order with move controls.
        List<QOption> seed = new ArrayList<>(orEmpty(q.items()));
        if (!current.isEmpty()) {
            // Reorder to match the saved response order.
            List<QOption> reordered = new ArrayList<>();
            for (String id : current) {
                seed.stream().filter(i -> i.id().equals(id)).findFirst().ifPresent(reordered::add);
            }
            for (QOption i : seed) {
                if (current.stream().noneMatch(id -> id.equals(i.id()))) reordered.add(i);
            }
            seed = reordered;
        }
        final List<QOption> items = seed;

        JPanel panel = new JPanel(new MigLayout("insets 0, wrap 1, gapy 3"));
        panel.setOpaque(false);

        for (int i = 0; i < items.size(); i++) {
            QOption opt = items.get(i);
            JPanel row = new JPanel(new MigLayout("insets 0", "[]8[grow][][]"));
            row.setOpaque(false);
            JLabel rank = new JLabel((i + 1) + ".");
            rank.setFont(rank.getFont().deriveFont(Font.BOLD));
            JLabel label = new JLabel(opt.label());
            JButton up = smallButton("Up");
            JButton down = smallButton("Down");
            int idx = i;
            up.addActionListener(e -> {
                if (idx > 0) {
                    items.add(idx - 1, items.remove(idx));
                    rebuildOrdering(panel, items, onResponse);
                }
            });
            down.addActionListener(e -> {
                if (idx < items.size() - 1) {
                    items.add(idx + 1, items.remove(idx));
                    rebuildOrdering(panel, items, onResponse);
                }
            });
            row.add(rank);
            row.add(label, "growx");
            row.add(up);
            row.add(down);
            panel.add(row, "growx");
        }
        return panel;
    }

    private static void rebuildOrdering(JPanel panel, List<QOption> items, Consumer<Object> onResponse) {
        panel.removeAll();
        for (int i = 0; i < items.size(); i++) {
            QOption opt = items.get(i);
            JPanel row = new JPanel(new MigLayout("insets 0", "[]8[grow][][]"));
            row.setOpaque(false);
            JLabel rank = new JLabel((i + 1) + ".");
            rank.setFont(rank.getFont().deriveFont(Font.BOLD));
            JLabel label = new JLabel(opt.label());
            JButton up = smallButton("Up");
            JButton down = smallButton("Down");
            int idx = i;
            up.addActionListener(e -> {
                if (idx > 0) {
                    items.add(idx - 1, items.remove(idx));
                    rebuildOrdering(panel, items, onResponse);
                }
            });
            down.addActionListener(e -> {
                if (idx < items.size() - 1) {
                    items.add(idx + 1, items.remove(idx));
                    rebuildOrdering(panel, items, onResponse);
                }
            });
            row.add(rank);
            row.add(label, "growx");
            row.add(up);
            row.add(down);
            panel.add(row, "growx");
        }
        panel.revalidate();
        panel.repaint();
        onResponse.accept(items.stream().map(QOption::id).toList());
    }

    // ── fill blank ───────────────────────────────────────────────────────

    private static JComponent fillBlank(Question q, List<String> existing, Consumer<Object> onResponse) {
        int blanks = q.answers() == null ? 1 : q.answers().size();
        List<JTextField> fields = new ArrayList<>();
        Runnable fire = () -> {
            List<String> values = new ArrayList<>();
            for (JTextField f : fields) values.add(f.getText());
            onResponse.accept(values);
        };
        // Walk text; {{blank}} placeholders become inline fields.
        String text = q.text() == null ? "" : q.text();
        java.util.List<String> parts = new ArrayList<>(
                java.util.Arrays.asList(text.split("\\{\\{blank}}", -1)));
        JPanel panel = new JPanel(new MigLayout("insets 0, wrap", "[]"));
        panel.setOpaque(false);
        panel.add(wrapText(parts.get(0)), "");
        for (int i = 1; i < parts.size(); i++) {
            JTextField field = new JTextField(10);
            if (i - 1 < existing.size()) field.setText(existing.get(i - 1));
            int idx = i - 1;
            field.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                public void insertUpdate(javax.swing.event.DocumentEvent e) {
                    fire.run();
                }

                public void removeUpdate(javax.swing.event.DocumentEvent e) {
                    fire.run();
                }

                public void changedUpdate(javax.swing.event.DocumentEvent e) {
                    fire.run();
                }
            });
            fields.add(field);
            panel.add(field, "split 2, flowx");
            panel.add(wrapText(parts.get(i)), "");
        }
        panel.putClientProperty("blanks", blanks);
        return panel;
    }

    private static JComponent wrapText(String s) {
        if (s == null || s.isEmpty()) return new JLabel("");
        MarkdownPane p = new MarkdownPane();
        p.setFont(p.getFont().deriveFont(12f));
        p.setMarkdown(s);
        return p;
    }

    // ── matching ─────────────────────────────────────────────────────────

    private static JComponent matching(Question q, Map<String, String> existing, Consumer<Object> onResponse) {
        // Web MatchingAnswer parity: one bordered card per prompt, label left,
        // wide select right with a "Select an option…" placeholder.
        JPanel panel = new JPanel(new MigLayout("insets 0, wrap 1, gapy 2", "[grow]"));
        panel.setOpaque(false);
        List<JComboBox<String>> combos = new ArrayList<>();
        for (QOption prompt : orEmpty(q.prompts())) {
            JPanel row = new JPanel(new MigLayout("fillx, insets 10 12, wrap 2", "[grow][240!]"));
            row.setBorder(BorderFactory.createLineBorder(
                    UIManager.getColor("Component.borderColor")));
            MarkdownPane label = new MarkdownPane();
            label.setFont(label.getFont().deriveFont(12f));
            label.setMarkdown(prompt.label());
            label.setFocusable(false);
            row.add(label, "growx, aligny center");
            JComboBox<String> combo = new JComboBox<>();
            combo.addItem("Select an option…");
            for (QOption resp : orEmpty(q.responses())) {
                combo.addItem(resp.label());
            }
            String selectedLabel = null;
            if (existing.get(prompt.id()) != null) {
                selectedLabel = orEmpty(q.responses()).stream()
                        .filter(r -> r.id().equals(existing.get(prompt.id())))
                        .map(QOption::label).findFirst().orElse(null);
            }
            if (selectedLabel != null) combo.setSelectedItem(selectedLabel);
            combo.putClientProperty("promptId", prompt.id());
            combo.addActionListener(e -> {
                Map<String, String> answer = new LinkedHashMap<>();
                for (JComboBox<String> cb : combos) {
                    String pid = (String) cb.getClientProperty("promptId");
                    String chosen = (String) cb.getSelectedItem();
                    String rid = orEmpty(q.responses()).stream()
                            .filter(r -> r.label().equals(chosen)).map(QOption::id).findFirst().orElse(null);
                    if (rid != null) answer.put(pid, rid);
                }
                onResponse.accept(answer);
            });
            combos.add(combo);
            row.add(combo, "aligny center, wrap");
            panel.add(row, "growx, gapbottom 4");
        }
        return panel;
    }

    // ── helpers ──────────────────────────────────────────────────────────

    private static JPanel optionRow(AbstractButton input, JComponent label) {
        JPanel row = new JPanel();
        row.setOpaque(false);
        GroupLayout layout = new GroupLayout(row);
        row.setLayout(layout);
        layout.setHorizontalGroup(layout.createSequentialGroup()
                .addComponent(input)
                .addGap(8)
                .addComponent(label, 0, GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE));
        layout.setVerticalGroup(layout.createParallelGroup(GroupLayout.Alignment.BASELINE)
                .addComponent(input)
                .addComponent(label));
        return row;
    }

    private static JButton smallButton(String text) {
        JButton b = new JButton(text);
        b.setMargin(new Insets(0, 4, 0, 4));
        b.putClientProperty("JButton.buttonType", "flat");
        return b;
    }

    private static List<QOption> orEmpty(List<QOption> list) {
        return list == null ? List.of() : list;
    }

    private static String str(Object o) {
        return o instanceof String s ? s : null;
    }

    private static Boolean bool(Object o) {
        return o instanceof Boolean b ? b : null;
    }

    @SuppressWarnings("unchecked")
    private static List<String> list(Object o) {
        if (o instanceof List<?> l) return l.stream().map(String::valueOf).toList();
        return List.of();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> map(Object o) {
        if (o instanceof Map<?, ?> m) {
            Map<String, String> out = new LinkedHashMap<>();
            m.forEach((k, v) -> out.put(String.valueOf(k), String.valueOf(v)));
            return out;
        }
        return Map.of();
    }
}
