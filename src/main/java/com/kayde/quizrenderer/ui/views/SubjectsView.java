package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.api.LookupDao;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.Refreshable;
import com.kayde.quizrenderer.ui.UiMetrics;
import com.kayde.quizrenderer.ui.components.Columns;
import com.kayde.quizrenderer.ui.components.Dialogs;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.components.TableView;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.shell.Navigator;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.util.List;

/** Subject directory; choosing a subject opens the quiz library filtered to it. */
public final class SubjectsView extends JPanel implements Refreshable {

    private final Navigator navigator;
    private final LookupDao lookups = new LookupDao();
    private final TableView<LookupDao.SubjectRow> table;
    private final JLabel summary = Labels.description(" ");
    private final JButton browseButton;

    public SubjectsView(Navigator navigator, AppContext ctx) {
        super(new MigLayout("fill, insets " + UiMetrics.PAGE_INSET + ", wrap 1", "[grow]"));
        this.navigator = navigator;

        table = TableView.of(I18n.tr("subjects.title"),
                Columns.text(I18n.tr("subjects.col.subject"), 220, LookupDao.SubjectRow::name),
                Columns.number(I18n.tr("subjects.col.activeQuizzes"), 110, LookupDao.SubjectRow::quizCount),
                Columns.mutedText(I18n.tr("subjects.col.description"), 480, LookupDao.SubjectRow::description));
        table.onActivate(subject -> navigator.showQuizzesFiltered(subject.id(), null));
        table.setEmptyText(I18n.tr("subjects.empty"));

        browseButton = table.openButton(I18n.tr("subjects.browse"));
        browseButton.setEnabled(false);

        add(Panels.header(I18n.tr("subjects.title"),
                I18n.tr("subjects.description"),
                Panels.actions(browseButton)), "growx");
        add(table, "grow, pushy, gaptop " + UiMetrics.SECTION_GAP);
        add(summary, "growx, gaptop " + UiMetrics.CONTROL_GAP);
    }

    @Override
    public void refresh() {
        summary.setText(I18n.tr("subjects.loading"));
        Tasks.run("Subjects", lookups::subjects, subjects -> {
            table.setRows(subjects);
            summary.setText(I18n.plural("subjects.count", subjects.size()));
        }, error -> {
            table.setMessage(I18n.tr("subjects.loadError", Dialogs.describe(error)));
            summary.setText(" ");
        });
    }

    /** Rows currently shown, for tests. */
    List<LookupDao.SubjectRow> rows() {
        return table.model().rows();
    }
}
