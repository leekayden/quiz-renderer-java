package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.db.LookupDao;
import com.kayde.quizrenderer.core.db.QuizDao;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.components.Tasks;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.*;

/**
 * Quiz browsing: Active / Archived / External status tabs with counts, search,
 * subject filter, pagination and the card grid. Web parity for quizzes page.
 */
public class QuizzesView extends JPanel implements MainFrame.Refreshable {

    private static final int PAGE_SIZE = 20;

    private final MainFrame frame;
    private final AppContext ctx;
    private final QuizDao quizDao = new QuizDao();
    private final LookupDao lookupDao = new LookupDao();

    private final Map<QuizDao.Status, JToggleButton> tabs = new EnumMap<>(QuizDao.Status.class);
    private final JTextField searchField = new JTextField(16);
    private final JComboBox<SubjectItem> subjectCombo = new JComboBox<>();
    private final JPanel grid = new JPanel(new MigLayout("fillx, wrap 3, insets 0, gapy 10", "[grow][grow][grow]"));
    private final JLabel subtitle = Tasks.muted(" ");
    private final JPanel pager = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));

    private QuizDao.Status status = QuizDao.Status.ACTIVE;
    private int page = 1;
    private long total = 0;
    private String pendingSubjectId;   // set by SubjectsView navigation
    private String pendingGroupId;

    private record SubjectItem(String id, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    public QuizzesView(MainFrame frame, AppContext ctx) {
        this.frame = frame;
        this.ctx = ctx;
        setLayout(new MigLayout("fill, insets 20, wrap 1", "[grow]"));
        buildUi();
    }

    /** Navigation hook: open the quizzes view pre-filtered. */
    public void presetFilter(String subjectId, String groupId) {
        this.pendingSubjectId = subjectId;
        this.pendingGroupId = groupId;
        this.page = 1;
    }

    private void buildUi() {
        JPanel header = new JPanel(new MigLayout("insets 0, wrap 1", "[grow][]"));
        header.add(Tasks.heading("Quizzes", 18f), "alignx left, split 2");
        JButton newQuiz = new JButton("New Quiz");
        newQuiz.setEnabled(ctx.isLoggedIn());
        newQuiz.addActionListener(e ->
                QuizEditorDialog.openNew(frame, ctx, id -> frame.openQuizDetail(id)));
        header.add(newQuiz, "aligny top, gapleft push, wrap");
        header.add(subtitle, "wrap 8");

        // Status tabs
        JPanel tabRow = new JPanel();
        tabRow.setLayout(new BoxLayout(tabRow, BoxLayout.X_AXIS));
        ButtonGroup group = new ButtonGroup();
        for (QuizDao.Status s : QuizDao.Status.values()) {
            JToggleButton b = new JToggleButton(s.name().substring(0, 1) + s.name().substring(1).toLowerCase());
            b.putClientProperty("JButton.buttonType", "tab");
            b.addActionListener(e -> {
                status = s;
                page = 1;
                reload();
            });
            group.add(b);
            tabRow.add(b);
            tabRow.add(Box.createHorizontalStrut(2));
            tabs.put(s, b);
        }

        // Filter row
        JPanel filters = new JPanel(new MigLayout("insets 0", "[][][][]"));
        subjectCombo.addItem(new SubjectItem("", "All subjects"));
        searchField.addActionListener(e -> reload());
        JButton filterBtn = new JButton("Filter");
        filterBtn.addActionListener(e -> reload());
        JButton clearBtn = new JButton("Clear");
        clearBtn.addActionListener(e -> {
            searchField.setText("");
            subjectCombo.setSelectedIndex(0);
            pendingSubjectId = null;
            pendingGroupId = null;
            reload();
        });
        filters.add(searchField);
        filters.add(subjectCombo);
        filters.add(filterBtn);
        filters.add(clearBtn);

        JScrollPane scroll = new JScrollPane(grid);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        scroll.setPreferredSize(new Dimension(0, 0));

        add(header, "growx");
        add(tabRow, "growx, gapbottom 6");
        add(filters, "growx, gapbottom 10");
        add(scroll, "grow, pushy");
        add(pager, "growx");
    }

    @Override
    public void refresh() {
        loadSubjects();
        if (pendingSubjectId != null) {
            for (int i = 0; i < subjectCombo.getItemCount(); i++) {
                if (pendingSubjectId.equals(subjectCombo.getItemAt(i).id())) {
                    subjectCombo.setSelectedIndex(i);
                    break;
                }
            }
        }
        reload();
    }

    private void loadSubjects() {
        Tasks.run("Subjects", lookupDao::subjects, subjects -> {
            subjectCombo.removeAllItems();
            subjectCombo.addItem(new SubjectItem("", "All subjects"));
            for (LookupDao.SubjectRow s : subjects) {
                subjectCombo.addItem(new SubjectItem(s.id(), s.name() + " (" + s.quizCount() + ")"));
            }
        }, err -> subtitle.setText("Could not load subjects: " + err.getMessage()));
    }

    private void reload() {
        SubjectItem selected = subjectCombo.getItemAt(subjectCombo.getSelectedIndex());
        String rawSubject = selected == null ? "" : selected.id();
        if (rawSubject.isEmpty() && pendingSubjectId != null) rawSubject = pendingSubjectId;
        final String subjectId = rawSubject;
        String rawSearch = searchField.getText().trim();
        final String search = rawSearch.isEmpty() ? null : rawSearch;
        final String groupId = pendingGroupId;
        boolean guest = !ctx.isLoggedIn();

        QuizDao.Filters f = new QuizDao.Filters(
                subjectId.isEmpty() ? null : subjectId,
                groupId,
                search,
                status, page, PAGE_SIZE, guest);

        Tasks.run("Quizzes", () -> {
            QuizDao.Page result = quizDao.page(f);
            QuizDao.Counts counts = quizDao.counts(subjectId.isEmpty() ? null : subjectId,
                    groupId, search, guest);
            return new Object[]{result, counts};
        }, data -> {
            QuizDao.Page result = (QuizDao.Page) data[0];
            QuizDao.Counts counts = (QuizDao.Counts) data[1];
            total = result.total();
            render(result.rows(), counts);
        }, err -> {
            grid.removeAll();
            grid.add(Tasks.muted("Could not load quizzes: " + err.getMessage()));
            grid.revalidate();
            grid.repaint();
        });
    }

    private void render(List<QuizDao.QuizRow> rows, QuizDao.Counts counts) {
        tabs.get(QuizDao.Status.ACTIVE).setText("Active " + counts.active());
        tabs.get(QuizDao.Status.ARCHIVED).setText("Archived " + counts.archived());
        tabs.get(QuizDao.Status.EXTERNAL).setText("External " + counts.external());
        tabs.get(status).setSelected(true);

        subtitle.setText(switch (status) {
            case ARCHIVED -> total + (total == 1 ? " archived quiz" : " archived quizzes");
            case EXTERNAL -> total + (total == 1 ? " external quiz · from sibling apps via webhooks"
                    : " external quizzes · from sibling apps via webhooks");
            default -> total + (total == 1 ? " active quiz" : " active quizzes")
                    + " · " + counts.archived() + " archived · " + counts.external() + " external";
        });

        grid.removeAll();
        if (rows.isEmpty()) {
            grid.add(Tasks.muted(switch (status) {
                case ARCHIVED -> "No archived quizzes. Quizzes move here after 7 days.";
                case EXTERNAL -> "No external quizzes yet. Quizzes pushed by source apps appear here.";
                default -> "No active quizzes found.";
            }), "growx, aligny center, gaptop 40, gapbottom 40");
        } else {
            for (QuizDao.QuizRow q : rows) {
                grid.add(new QuizCard(q, this::openQuiz), "growx, height 150!");
            }
        }
        renderPager();
        grid.revalidate();
        grid.repaint();
    }

    private void renderPager() {
        pager.removeAll();
        int totalPages = (int) Math.ceil(total / (double) PAGE_SIZE);
        if (totalPages > 1) {
            JButton prev = new JButton("‹ Prev");
            prev.setEnabled(page > 1);
            prev.addActionListener(e -> {
                page--;
                reload();
            });
            pager.add(prev);
            JLabel label = new JLabel("  Page " + page + " of " + totalPages + "  ");
            pager.add(label);
            JButton next = new JButton("Next ›");
            next.setEnabled(page < totalPages);
            next.addActionListener(e -> {
                page++;
                reload();
            });
            pager.add(next);
        }
        pager.revalidate();
    }

    private void openQuiz(String quizId) {
        frame.openQuizDetail(quizId);
    }
}
