package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.db.QuizDao;
import com.kayde.quizrenderer.core.quiz.Expiry;
import com.kayde.quizrenderer.ui.components.Badges;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;

/** One quiz card in the grid — mirrors the web card's badges and meta row. */
final class QuizCard extends JPanel {

    QuizCard(QuizDao.QuizRow quiz, java.util.function.Consumer<String> onOpen) {
        setLayout(new MigLayout("insets 12, wrap 1, hidemode 3", "[grow]"));
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UIManager.getColor("Component.borderColor")),
                BorderFactory.createEmptyBorder(4, 4, 4, 4)));

        boolean expired = Expiry.isExpired(quiz.expiresAt());
        boolean external = quiz.sourceApp() != null;

        JLabel title = new JLabel(quiz.title());
        title.setFont(title.getFont().deriveFont(Font.BOLD, 13f));
        add(title, "growx");

        JPanel badges = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        badges.setOpaque(false);
        if (external) badges.add(Badges.pill(quiz.sourceApp(), ThemeManager.accent()));
        if (expired) badges.add(Badges.muted("Archived"));
        if (quiz.accessCode() != null) badges.add(Badges.pill("Code", ThemeManager.warning()));
        badges.add(Badges.muted(quiz.isPublic() ? "Public" : "Private"));
        add(badges, "growx");

        if (quiz.description() != null && !quiz.description().isBlank()) {
            String plain = com.kayde.quizrenderer.ui.components.MarkdownPane.plainText(quiz.description());
            if (plain.length() > 140) plain = plain.substring(0, 140) + "…";
            JLabel desc = new JLabel("<html>" + escape(plain) + "</html>");
            desc.setFont(desc.getFont().deriveFont(11f));
            desc.setForeground(ThemeManager.mutedFg());
            add(desc, "growx, gapbottom 4");
        }

        JPanel meta = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        meta.setOpaque(false);
        JLabel count = Badges.muted(quiz.questionCount() + " q");
        JLabel mode = Badges.muted(quiz.feedbackMode().toLowerCase());
        JLabel expiry = Badges.muted(expired
                ? "Expired " + Expiry.formatDate(quiz.expiresAt())
                : Expiry.label(quiz.expiresAt()));
        if (!expired && quiz.expiresAt() != null) {
            expiry.setForeground(ThemeManager.accent().darker());
        }
        meta.add(count);
        meta.add(mode);
        meta.add(expiry);
        if (quiz.subjectName() != null) {
            JLabel subject = Badges.muted(quiz.subjectName());
            meta.add(subject);
        }
        add(meta, "growx, gaptop 4, pushy");

        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                onOpen.accept(quiz.id());
            }

            @Override
            public void mouseEntered(java.awt.event.MouseEvent e) {
                setBorder(BorderFactory.createLineBorder(ThemeManager.accent()));
            }

            @Override
            public void mouseExited(java.awt.event.MouseEvent e) {
                setBorder(BorderFactory.createLineBorder(UIManager.getColor("Component.borderColor")));
            }
        });
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;")
                .substring(0, Math.min(s.length(), 140));
    }
}
