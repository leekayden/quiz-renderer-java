package com.kayde.quizrenderer.ui.components;

import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.UiMetrics;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.FlowLayout;
import java.awt.event.KeyEvent;
import java.util.function.IntConsumer;

/**
 * Page control for paged tables: Previous / "Page 2 of 5 · 20 per page" / Next.
 *
 * <p>Shows nothing when everything fits on one page, which keeps short lists
 * free of dead controls.
 */
public final class Pager extends JPanel {

    private final IntConsumer onPage;
    private final JButton previous = Buttons.secondary(I18n.tr("pager.previous"), null);
    private final JButton next = Buttons.secondary(I18n.tr("pager.next"), null);
    private final JLabel status = Labels.muted(" ");

    private int page = 1;
    private int pageSize = 20;
    private long total;

    public Pager(IntConsumer onPage) {
        super(new FlowLayout(FlowLayout.CENTER, UiMetrics.CONTROL_GAP, 0));
        this.onPage = onPage;
        setOpaque(false);
        previous.addActionListener(e -> request(page - 1));
        next.addActionListener(e -> request(page + 1));
        previous.setMnemonic(KeyEvent.VK_P);
        next.setMnemonic(KeyEvent.VK_N);
        Buttons.describe(previous, I18n.tr("pager.previousName"), I18n.tr("pager.previousDescription"));
        Buttons.describe(next, I18n.tr("pager.nextName"), I18n.tr("pager.nextDescription"));
        add(previous);
        add(status);
        add(next);
        update();
    }

    /** Updates the control; the panel hides itself when only one page exists. */
    public void update(int page, int pageSize, long total) {
        this.page = Math.max(1, page);
        this.pageSize = Math.max(1, pageSize);
        this.total = Math.max(0, total);
        update();
    }

    private void request(int target) {
        int pages = pages();
        if (target < 1 || target > pages || target == page) {
            return;
        }
        onPage.accept(target);
    }

    private int pages() {
        return (int) Math.max(1, Math.ceil(total / (double) pageSize));
    }

    private void update() {
        int pages = pages();
        boolean visible = pages > 1;
        setVisible(visible);
        if (!visible) {
            return;
        }
        long from = (long) (page - 1) * pageSize + 1;
        long to = Math.min(total, (long) page * pageSize);
        status.setText(I18n.tr("pager.status", page, pages, from, to, total));
        previous.setEnabled(page > 1);
        next.setEnabled(page < pages);
    }
}
