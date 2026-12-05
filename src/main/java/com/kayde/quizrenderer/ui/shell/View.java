package com.kayde.quizrenderer.ui.shell;

import com.kayde.quizrenderer.core.i18n.I18n;

/**
 * Every destination in the main window, in sidebar order.
 *
 * <p>The enum is the single source of truth for navigation: the sidebar, the
 * View menu, the Ctrl+number shortcuts and the card layout all derive from it.
 * Adding a screen means adding a constant and a factory, nothing else.
 */
public enum View {

    DASHBOARD("nav.view.dashboard", "dashboard", Section.LEARN),
    QUIZZES("nav.view.quizzes", "quizzes", Section.LEARN),
    ATTEMPTS("nav.view.attempts", "attempts", Section.LEARN),
    SUBJECTS("nav.view.subjects", "subjects", Section.ORGANIZE),
    GROUPS("nav.view.groups", "groups", Section.ORGANIZE),
    UPLINK("nav.view.uplink", "uplink", Section.TOOLS),
    GENERATOR("nav.view.generator", "generator", Section.TOOLS),
    ADMIN_USERS("nav.view.adminUsers", "user", Section.ADMINISTRATION),
    ADMIN_SUBJECTS("nav.view.adminSubjects", "subjects", Section.ADMINISTRATION),
    ADMIN_GROUPS("nav.view.adminGroups", "groups", Section.ADMINISTRATION),
    ADMIN_ASSIGNMENTS("nav.view.adminAssignments", "assignments", Section.ADMINISTRATION),

    /** Pinned below the sections, at the foot of the sidebar. */
    ACCOUNT("nav.view.account", "account", Section.ACCOUNT);

    /** Sidebar grouping with its heading. */
    public enum Section {
        LEARN("nav.section.learn"),
        ORGANIZE("nav.section.organize"),
        TOOLS("nav.section.tools"),
        ADMINISTRATION("nav.section.administration"),
        /** Not a heading: the entry sits at the bottom of the sidebar. */
        ACCOUNT("nav.section.account");

        private final String key;

        Section(String key) {
            this.key = key;
        }

        public String label() {
            return I18n.tr(key);
        }
    }

    private final String labelKey;
    private final String icon;
    private final Section section;

    View(String labelKey, String icon, Section section) {
        this.labelKey = labelKey;
        this.icon = icon;
        this.section = section;
    }

    public String label() {
        return I18n.tr(labelKey);
    }

    /** Name of the SVG in {@code ui/icons}, without extension. */
    public String icon() {
        return icon;
    }

    public Section section() {
        return section;
    }

    public boolean adminOnly() {
        return section == Section.ADMINISTRATION;
    }

    /**
     * True for destinations that sit at the foot of the sidebar rather than
     * under a section heading. They keep their own row, so they stay reachable
     * however long the section list grows.
     */
    public boolean pinnedBottom() {
        return section == Section.ACCOUNT;
    }

    /** Views that need an account: personal data or writes. */
    public boolean requiresSignIn() {
        return this == DASHBOARD || this == ATTEMPTS || this == UPLINK || adminOnly();
    }
}
