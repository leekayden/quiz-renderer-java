package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.auth.AuthService;
import com.kayde.quizrenderer.core.auth.SessionUser;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.Refreshable;
import com.kayde.quizrenderer.ui.UiMetrics;
import com.kayde.quizrenderer.ui.components.Badges;
import com.kayde.quizrenderer.ui.components.Buttons;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.shell.Navigator;
import com.kayde.quizrenderer.ui.theme.Palette;
import net.miginfocom.swing.MigLayout;

import javax.swing.Action;
import javax.swing.JPanel;
import java.awt.event.ActionEvent;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Account page: which account this window is signed in with, how that session
 * was started (password, Google, a handoff link), when it began and expires,
 * the sign-in methods the account has linked, and the way out.
 *
 * <p>Guests get the same page with an explanation and a sign-in button, because
 * "where am I signed in?" has an answer in every mode.
 */
public final class AccountView extends JPanel implements Refreshable {

    private static final DateTimeFormatter WHEN = DateTimeFormatter
            .ofPattern("d MMM yyyy, HH:mm", Locale.getDefault());

    private final Navigator navigator;
    private final AppContext ctx;
    private final Action signOut;
    private final JPanel body = Panels.column();

    public AccountView(Navigator navigator, AppContext ctx, Action signOut) {
        super(new MigLayout("fill, insets " + UiMetrics.PAGE_INSET + ", wrap 1", "[grow]"));
        this.navigator = navigator;
        this.ctx = ctx;
        this.signOut = signOut;

        add(Panels.header(I18n.tr("account.title"),
                I18n.tr("account.description"), null), "growx");
        add(Panels.pageScroll(body), "grow, pushy, gaptop " + UiMetrics.SECTION_GAP);
    }

    @Override
    public void refresh() {
        if (!ctx.isLoggedIn()) {
            renderGuest();
            return;
        }
        SessionUser user = ctx.user();
        Panels.clear(body);
        body.add(Labels.muted("Reading session details…"));
        Tasks.run("Account details",
                () -> new Details(ctx.auth.sessionInfo(),
                        ctx.auth.linkedSignInMethods(user.id())),
                details -> renderAccount(user, details),
                error -> renderAccount(user, new Details(null, null)));
    }

    // ── signed in ───────────────────────────────────────────────────────────

    private void renderAccount(SessionUser user, Details details) {
        Panels.clear(body);

        JPanel card = Panels.card();
        card.add(Labels.subtitle(user.displayName()), "growx");
        card.add(Labels.muted(user.email()), "growx");
        card.add(Badges.pill(user.isAdmin() ? "Administrator" : "Student",
                user.isAdmin() ? Palette.accent() : Palette.mutedText()), "gaptop 6");

        card.add(Panels.separator(), "growx, gaptop 12, gapbottom 10");

        card.add(row("Signed in with", ctx.auth.signInMethod()), "growx");
        card.add(row("Signed in via", clientText(details.session())), "growx, gaptop 6");
        card.add(row("Session started", when(details.session() == null
                ? null : details.session().createdAt())), "growx, gaptop 6");
        card.add(row("Session expires", when(details.session() == null
                ? null : details.session().expiresAt())), "growx, gaptop 6");
        card.add(row("Linked sign-in methods", methodsText(details.methods())),
                "growx, gaptop 6");

        if (details.session() == null) {
            card.add(Labels.small("Session details need the database; they will appear "
                    + "once the connection is back."), "growx, gaptop 10");
        }

        AuthService.SessionInfo session = details.session();
        String note = session == null ? ""
                : session.fromDesktopClient()
                ? "This session lives in the shared session table, so the web app "
                        + "accepts it too."
                : "A session started in the web app works here as well — signing out "
                        + "here ends it for both.";
        if (!note.isEmpty()) {
            card.add(Labels.small(note), "growx, gaptop 10");
        }

        card.add(actions(false), "growx, gaptop 16");
        body.add(card, "growx");

        body.add(Labels.small("Signing out closes this window and returns you to "
                + "the sign-in screen."), "growx, gaptop 10");
    }

    private String clientText(AuthService.SessionInfo session) {
        if (session == null) {
            return "Unknown";
        }
        if (session.fromDesktopClient()) {
            return "Quiz Renderer desktop client";
        }
        String agent = session.userAgent();
        return agent == null || agent.isBlank() ? "The web app" : "Another client";
    }

    private String methodsText(List<String> methods) {
        if (methods == null) {
            return "Unknown — database unavailable";
        }
        if (methods.isEmpty()) {
            return "None linked";
        }
        return String.join(", ", methods);
    }

    // ── guest ───────────────────────────────────────────────────────────────

    private void renderGuest() {
        Panels.clear(body);
        JPanel card = Panels.card();
        card.add(Labels.subtitle("Browsing as a guest"), "growx");
        card.add(Labels.muted("No account is signed in."), "growx");
        card.add(Panels.separator(), "growx, gaptop 12, gapbottom 10");
        card.add(Labels.body("Guest attempts are not saved, and quizzes that need an "
                + "account stay closed."), "growx");
        card.add(actions(true), "growx, gaptop 16");
        body.add(card, "growx");
    }

    private JPanel actions(boolean guest) {
        JPanel row = new JPanel(new MigLayout("insets 0", "[]8[]"));
        row.setOpaque(false);
        if (guest) {
            row.add(Buttons.primary(I18n.tr("account.signIn"), () -> navigator.signIn()));
            row.add(Buttons.flat(I18n.tr("common.refresh"), navigator::refresh));
        } else {
            if (signOut != null) {
                row.add(Buttons.primary(I18n.tr("account.signOut"), () -> signOut.actionPerformed(
                        new ActionEvent(this, ActionEvent.ACTION_PERFORMED, "signOut"))));
            }
            row.add(Buttons.secondary(I18n.tr("common.refresh"), navigator::refresh));
        }
        return row;
    }

    /**
     * One label/value line. The caption keeps a fixed width so the values line
     * up down the card.
     */
    private JPanel row(String caption, String value) {
        JPanel row = new JPanel(new MigLayout("insets 0", "[160!][grow]"));
        row.setOpaque(false);
        row.add(Labels.small(caption));
        row.add(Labels.body(value == null ? "—" : value), "growx");
        return row;
    }

    private static String when(Instant instant) {
        if (instant == null) {
            return "Unknown";
        }
        return WHEN.format(instant.atZone(ZoneId.systemDefault()));
    }

    /** What the page needs from the database; either part may be missing. */
    private record Details(AuthService.SessionInfo session, List<String> methods) {
    }
}
