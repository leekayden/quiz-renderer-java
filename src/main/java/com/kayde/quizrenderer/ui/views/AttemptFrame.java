package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.db.QuizDao;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.components.Tasks;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;
import java.util.List;

/** Placeholder attempt window — replaced with the full experience in Phase 6. */
public final class AttemptFrame extends JFrame {

    private AttemptFrame() {
    }

    public static void open(MainFrame frame, AppContext ctx, String quizId, String attemptId) {
        JOptionPane.showMessageDialog(frame,
                "The quiz attempt experience lands in Phase 6.\n(quizId=" + quizId
                        + (attemptId != null ? ", resume=" + attemptId : ", new attempt") + ")",
                "Coming soon", JOptionPane.INFORMATION_MESSAGE);
    }
}
