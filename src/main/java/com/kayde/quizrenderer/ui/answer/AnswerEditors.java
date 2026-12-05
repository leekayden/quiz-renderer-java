package com.kayde.quizrenderer.ui.answer;

import com.kayde.quizrenderer.core.i18n.I18n;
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
 * the attempt through {@link #onResponse}. Responses use the same shapes as
 * the web app: String / Boolean / List&lt;String&gt; / Map.
 *
 * <p>Stock components at look-and-feel defaults: a radio button or a check
 * box beside the option text, a text area, a list with Up and Down buttons, a
 * dropdown. The option text is a {@link MarkdownPane}, because an option may
 * hold Markdown or LaTeX.
 */
public final class AnswerEditors {

    /** Rows an ordering list shows before it scrolls. */
    private static final int MAX_VISIBLE_ITEMS = 8;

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
            default -> new JLabel(I18n.tr("answer.unsupportedType", q.type()));
        };
    }

    /**
     * Makes an editor with options show a response, without reporting it back.
     * A number key uses this: the answer changes under the editor, and the
     * editor follows it in place instead of being rebuilt. The selection
     * moves straight to its place, with no click animation. An editor without
     * options, such as a text box, has nothing to show this way.
     */
    public static void show(JComponent editor, Object response) {
        if (editor.getClientProperty(SHOWN_RESPONSE) instanceof Consumer<?> show) {
            @SuppressWarnings("unchecked")
            Consumer<Object> accept = (Consumer<Object>) show;
            accept.accept(response);
        }
    }

    /** What an editor calls to show a response; only editors with options have one. */
    private static final Object SHOWN_RESPONSE = new Object();

    private static <T extends JComponent> T showing(T editor, Consumer<Object> show) {
        editor.putClientProperty(SHOWN_RESPONSE, show);
        return editor;
    }

    // ── single ───────────────────────────────────────────────────────────

    private static JComponent single(Question q, String selected, Consumer<Object> onResponse) {
        JPanel panel = new JPanel(new MigLayout("insets 0, wrap 1, gapy 4"));
        ButtonGroup group = new ButtonGroup();
        Map<String, JRadioButton> buttons = new LinkedHashMap<>();
        for (QOption opt : orEmpty(q.options())) {
            JRadioButton b = new JRadioButton();
            b.getAccessibleContext().setAccessibleName(MarkdownPane.plainText(opt.label()));
            group.add(b);
            MarkdownPane label = new MarkdownPane(true);
            label.setMarkdown(opt.label());
            label.setFocusable(false);
            JPanel row = optionRow(b, label);
            if (opt.id().equals(selected)) b.setSelected(true);
            b.addActionListener(e -> onResponse.accept(opt.id()));
            // Clicking the text selects the radio too.
            label.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    if (b.isEnabled()) {
                        b.doClick();
                    }
                }
            });
            buttons.put(opt.id(), b);
            panel.add(row, "growx");
        }
        return showing(panel, chosen -> buttons.forEach((id, button) -> button.setSelected(id.equals(chosen))));
    }

    // ── multiple ─────────────────────────────────────────────────────────

    private static JComponent multiple(Question q, List<String> selected, Consumer<Object> onResponse) {
        JPanel panel = new JPanel(new MigLayout("insets 0, wrap 1, gapy 4"));
        List<JCheckBox> boxes = new ArrayList<>();
        Map<String, JCheckBox> byId = new LinkedHashMap<>();
        for (QOption opt : orEmpty(q.options())) {
            JCheckBox b = new JCheckBox();
            b.getAccessibleContext().setAccessibleName(MarkdownPane.plainText(opt.label()));
            if (selected.contains(opt.id())) b.setSelected(true);
            MarkdownPane label = new MarkdownPane(true);
            label.setMarkdown(opt.label());
            label.setFocusable(false);
            JPanel row = optionRow(b, label);
            label.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    if (!b.isEnabled()) {
                        return;
                    }
                    b.setSelected(!b.isSelected());
                    fireMultiple(boxes, q, onResponse);
                }
            });
            b.addActionListener(e -> fireMultiple(boxes, q, onResponse));
            boxes.add(b);
            byId.put(opt.id(), b);
            b.putClientProperty("optId", opt.id());
            panel.add(row, "growx");
        }
        return showing(panel, chosen -> byId.forEach((id, box) -> box.setSelected(list(chosen).contains(id))));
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
        JRadioButton trueB = new JRadioButton(I18n.tr("answer.true"));
        JRadioButton falseB = new JRadioButton(I18n.tr("answer.false"));
        ButtonGroup group = new ButtonGroup();
        group.add(trueB);
        group.add(falseB);
        if (Boolean.TRUE.equals(selected)) trueB.setSelected(true);
        if (Boolean.FALSE.equals(selected)) falseB.setSelected(true);
        trueB.addActionListener(e -> onResponse.accept(Boolean.TRUE));
        falseB.addActionListener(e -> onResponse.accept(Boolean.FALSE));
        panel.add(trueB);
        panel.add(falseB);
        return showing(panel, chosen -> {
            trueB.setSelected(Boolean.TRUE.equals(chosen));
            falseB.setSelected(Boolean.FALSE.equals(chosen));
        });
    }

    // ── short answer (+ virtual keyboard) ────────────────────────────────

    public static JComponent shortAnswer(String existing, Consumer<Object> onResponse, boolean withKeyboard) {
        JPanel panel = new JPanel(new MigLayout("insets 0, wrap 1", "[grow]"));
        // An open-ended answer does not fit on one line: four lines that wrap,
        // with its own scrollbar once the text outgrows the box.
        JTextArea field = new JTextArea(existing == null ? "" : existing, 4, 30);
        field.setLineWrap(true);
        field.setWrapStyleWord(true);
        field.setToolTipText(I18n.tr("answer.shortAnswer.tooltip"));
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
        JScrollPane scroll = new JScrollPane(field);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        panel.add(scroll, "growx, wrap 2");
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

    /**
     * The items in a list beside Up and Down buttons, the way a desktop app
     * reorders a list. Moving an item reports the whole order, so the response
     * is simply the list from top to bottom.
     */
    private static JComponent ordering(Question q, List<String> current, Consumer<Object> onResponse) {
        DefaultListModel<QOption> model = new DefaultListModel<>();
        for (QOption item : orderedItems(orEmpty(q.items()), current)) {
            model.addElement(item);
        }

        JList<QOption> list = new JList<>(model);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setVisibleRowCount(Math.min(Math.max(model.size(), 1), MAX_VISIBLE_ITEMS));
        list.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> source, Object value, int index,
                                                          boolean selected, boolean cellHasFocus) {
                return super.getListCellRendererComponent(source,
                        ((QOption) value).label(), index, selected, cellHasFocus);
            }
        });

        JButton up = new JButton(I18n.tr("answer.up"));
        JButton down = new JButton(I18n.tr("answer.down"));
        up.setEnabled(false);
        down.setEnabled(false);
        list.addListSelectionListener(event -> {
            int index = list.getSelectedIndex();
            up.setEnabled(index > 0);
            down.setEnabled(index >= 0 && index < model.size() - 1);
        });
        Consumer<Integer> move = steps -> {
            int index = list.getSelectedIndex();
            int target = index + steps;
            if (index < 0 || target < 0 || target >= model.size()) {
                return;
            }
            QOption item = model.remove(index);
            model.add(target, item);
            list.setSelectedIndex(target);
            onResponse.accept(ids(model));
        };
        up.addActionListener(e -> move.accept(-1));
        down.addActionListener(e -> move.accept(1));

        JPanel panel = new JPanel(new BorderLayout(8, 0));
        JScrollPane scroll = new JScrollPane(list);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        panel.add(scroll, BorderLayout.CENTER);
        JPanel column = new JPanel(new GridLayout(0, 1, 0, 4));
        column.add(up);
        column.add(down);
        // North, so the buttons keep their own height however tall the list grows.
        JPanel side = new JPanel(new BorderLayout());
        side.add(column, BorderLayout.NORTH);
        panel.add(side, BorderLayout.EAST);
        return panel;
    }

    /** The items in the order the attempt saved, then any item the save left out. */
    private static List<QOption> orderedItems(List<QOption> authored, List<String> saved) {
        List<QOption> items = new ArrayList<>(authored);
        if (saved.isEmpty()) {
            return items;
        }
        List<QOption> ordered = new ArrayList<>();
        for (String id : saved) {
            items.stream().filter(i -> i.id().equals(id)).findFirst().ifPresent(ordered::add);
        }
        for (QOption item : items) {
            if (saved.stream().noneMatch(id -> id.equals(item.id()))) ordered.add(item);
        }
        return ordered;
    }

    private static List<String> ids(DefaultListModel<QOption> model) {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < model.size(); i++) {
            ids.add(model.get(i).id());
        }
        return ids;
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
        // The parts flow like a sentence: text, field, text. A part that does
        // not fit starts the next row whole, and the panel grows to hold it.
        JPanel panel = new JPanel(new WrappingFlowLayout());
        panel.add(wrapText(parts.get(0)));
        for (int i = 1; i < parts.size(); i++) {
            JTextField field = new JTextField(10);
            // Room around the field; the look-and-feel's border stays inside it.
            field.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createEmptyBorder(0, 6, 0, 6), field.getBorder()));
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
            panel.add(field);
            panel.add(wrapText(parts.get(i)));
        }
        panel.putClientProperty("blanks", blanks);
        return panel;
    }

    private static JComponent wrapText(String s) {
        if (s == null || s.isEmpty()) return new JLabel("");
        MarkdownPane p = new MarkdownPane(true);
        p.setMarkdown(s);
        return p;
    }

    // ── matching ─────────────────────────────────────────────────────────

    /** One row per prompt: the prompt on the left, its dropdown on the right. */
    private static JComponent matching(Question q, Map<String, String> existing, Consumer<Object> onResponse) {
        JPanel panel = new JPanel(new MigLayout("insets 0, wrap 1, gapy 6", "[grow]"));
        List<JComboBox<String>> combos = new ArrayList<>();
        for (QOption prompt : orEmpty(q.prompts())) {
            JPanel row = new JPanel(new MigLayout("fillx, insets 0, wrap 2", "[grow][240!]"));
            MarkdownPane label = new MarkdownPane(true);
            label.setMarkdown(prompt.label());
            label.setFocusable(false);
            row.add(label, "growx, aligny center");
            JComboBox<String> combo = new JComboBox<>();
            combo.addItem(I18n.tr("answer.matching.select"));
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
            panel.add(row, "growx");
        }
        return panel;
    }

    // ── helpers ──────────────────────────────────────────────────────────

    private static JPanel optionRow(AbstractButton input, JComponent label) {
        JPanel row = new JPanel();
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
