# quiz-renderer-java

A Java Swing + FlatLaf desktop client for **Quiz Renderer** — a full clone of
the Next.js web app, talking to the **same MySQL database** with secure,
interoperable authentication. The UI is a native desktop app (sidebar shell,
dialogs, tables/trees, a dedicated attempt window), not a port of the web UI.

## Quick start

Requirements: **JDK 21** (Adoptium on this machine) and nothing else — the
Gradle wrapper (`gradlew`) fetches Gradle itself.

```bash
# 1. Configure (first run creates ~/.quiz-renderer-java/config.properties —
#    fill in db.user/db.password, or accept the first-run import from the
#    sibling web repo's .env). See config.example.properties for all keys.

# 2. Run
./gradlew run

# 3. Headless sanity check against the shared DB
./gradlew run --args="--check"
```

On Windows, run `run.bat` from the project folder (or double-click it) to
compile and start the app.

## Build & package

```bash
./gradlew test                 # unit tests (incl. interop vectors)
./gradlew shadowJar            # fat JAR → build/libs/quiz-renderer-java-<v>-all.jar
java -jar build/libs/quiz-renderer-java-*-all.jar

./gradlew jpackageInstaller    # per-user MSI → build/installer/Quiz Renderer-<v>.msi
./gradlew appUpdateZip         # app-image ZIP → build/distributions/*.zip
```

Packaging runs `jpackage` from the Java 21 toolchain, not from `PATH`, so an
older JDK earlier on `PATH` cannot produce a mismatched runtime. The MSI is a
**per-user** install (`%LOCALAPPDATA%`, no admin rights, VS Code "user setup"
model), which is what lets the in-app updater replace files without a UAC
prompt. Building the MSI needs the WiX 3 toolset on `PATH`; the app-image ZIP
does not.

Pass `-PappVersion=x.y.z` to stamp a version other than the default.

## In-app updates

The installed Windows app silently checks GitHub Releases at startup and
provides a persistent update action in the sidebar and Help menu. Applying an
update requires confirmation; the app downloads the Windows app-image ZIP,
verifies GitHub's SHA-256 asset digest, then closes while a PowerShell helper
copies the files and relaunches it. Development runs do not apply updates.

The updater reads releases straight from `leekayden/quiz-renderer-java` — no
NAS, no bridge, no credential. **The repository and its release assets must be
public** for installed clients to reach GitHub's API.

Releasing: push a `vMAJOR.MINOR.PATCH` tag. The release workflow on
`windows-latest` runs the tests, builds both artefacts and attaches them:

| Asset | Purpose |
|---|---|
| `quiz-renderer-java-<v>-windows-x64.msi` | first install (per-user, no admin) |
| `quiz-renderer-java-<v>-windows-x64.zip` | app image the updater applies |

The workflow then reads the release back from the API and fails if either
asset lacks GitHub's SHA-256 digest — the updater refuses assets without one.

`release.ps1 -Version x.y.z` does the same from a local machine (needs `gh`
signed in and WiX on `PATH`); `-DryRun` builds and verifies without publishing.

In-place updates work only from an installed app image: a `gradlew run` build
has no `app\` folder beside an executable, so it never offers to replace
itself.

## Features (web parity)

- **Auth**: email/password against the shared Better Auth tables (scrypt
  N=16384 r=16 p=1, hex salt:hash — verified byte-compatible in both
  directions), Google sign-in via a loopback browser bridge, handoff-link
  login, guest mode, admin roles. Sessions live in the shared `Session`
  table, so a login here is a first-class session the web app honours too.
- **Quizzes**: Sortable quiz library table with status counts, search,
  subject filter, pagination, access details, and 7-day expiry with restore
  flow.
- **Taking quizzes**: cover notes screen, countdown timer (starts after the
  cover), question navigator, paginated + all-questions modes, progress
  tracking, per-question
  Check Answer with explanations and locking, all 7 question types
  (single, multiple, true-false, short-answer, ordering, fill-blank,
  matching), Markdown + LaTeX ($…$/$$…$$) rendering, Russian/Japanese
  virtual keyboard, deterministic per-attempt shuffling (identical to the
  web app), server-side re-scoring on submit, guest attempts, retakes.
  Short answers are a four-line text area (Enter checks, Shift+Enter breaks
  the line). The web client's shortcuts carry over: 1–9 pick or toggle an
  option, Enter checks (or moves on when there is nothing to check), ← and →
  change question, Escape clears the answer. They stand down while the learner
  types into an answer box. The attempt window has its own menu bar (Quiz,
  Question, Help); Help lists the keys, and Quiz has Submit (Ctrl+Enter).
- **Results**: score, correct-answer count, grade and grade points,
  review list in attempt order, delivery status + return-to-app links for
  external quizzes, offline-sync notes.
- **History**: sortable attempt history (resume / review / abandoned states),
  full attempt review screens, dashboard tables for assignments and recent
  attempts, grading scale, and offline quiz access.
- **Authoring**: create/edit quizzes with live JSON validation, file
  import, group multi-select, access codes, feedback modes, delete +
  restore (expiry dates). A protected quiz asks for its access code before any
  question loads, for every account — administrators included (the web app
  exempts them; this client does not).
- **Admin**: users & roles, subjects CRUD, groups tree CRUD + membership
  management, assignments (quiz XOR group, optional, due dates).
- **Offline uplink**: register quizzes for offline use (server
  `UplinkEntry` + local H2 store), take them disconnected, sync attempts
  as `SYNCED_FROM_OFFLINE` with re-scoring when back online.
- **AI Generator**: shows the prompt the web app would send while you fill
  in the form; it is rebuilt on every change, not on a button press (schema
  spec bundled verbatim), with copy + open-in-ChatGPT/Gemini/Claude.
  A copy confirms itself in the status bar — "Copied!" — without a dialog.
- **Docs**: bundled quiz-format + prompt documentation.
- **Account**: the entry pinned at the foot of the sidebar shows the signed-in
  account, how the session was started (password, Google, handoff link or a
  remembered token), which client created it (this desktop app or the web
  app), when it started and expires, the linked sign-in methods, and the way
  out. Guests get the same page with a sign-in button.
- **Webhooks**: signed `attempt.submitted` deliveries to source apps
  (HMAC-SHA256 over `timestamp.body`, retry with backoff, FAILED at 10
  attempts, batch retry) — identical scheme to the web app.
- **Theme**: one FlatLaf family for both light and dark (View → Dark
  theme), so control metrics, borders and focus rings stay identical when
  the theme switches. Colours and fonts come from `ui/theme` only.
- **Type**: fixed-width text — prompts, JSON, timers, scores and the code
  blocks in the documentation — is set in JetBrains Mono, bundled under
  `src/main/resources/fonts` together with its SIL Open Font License. Nothing
  has to be installed; an installed copy is used if the resource is missing.

## Shared-database contract

- Zero DDL: this app only issues DML against the Prisma-managed schema.
- `updatedAt` is stamped explicitly on every write (the column has no DB
  default; Prisma sets it client-side).
- DATETIME(3)/JSON/ENUM columns are written in the exact shapes the web
  app reads; ids are cuid-style strings.
- Scoring, feedback, shuffling, transliteration, grading and prompt
  templates are ports verified by unit tests against vectors generated
  from the web app's own code.

## Google sign-in bridge

The desktop client uses an RFC-8252-style loopback flow. The browser half
lives in the web app, `app/desktop/oauth-start/route.ts`:

1. The app opens `/desktop/oauth-start?port=<loopback>&state=<random>` in
   the browser (`core/auth/DesktopOAuth`).
2. If the browser has no session, the route sends it to
   `/login?next=<that path>`; the login page returns there after an email
   or Google sign-in.
3. Back on the route with a session, the web app stores a one-time code in
   the shared `Verification` table as `desktop-oauth:<code>` and redirects
   the browser to `http://127.0.0.1:<port>/callback?code=…&state=…`.
4. The desktop app checks the state, claims the code once and creates its
   own session.

The web app needs `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` in its
`.env`; `web.baseUrl` in the desktop config must point at that deployment.

## Configuration

`~/.quiz-renderer-java/config.properties` (gitignored; see
`config.example.properties`):

| key | purpose |
| --- | --- |
| `db.host/port/name/user/password` | shared MySQL connection |
| `web.baseUrl` | deployed web app (OAuth bridge, return links) |
| `externalApps` | JSON like the web's `EXTERNAL_APPS` (webhook secrets) |
| `theme` | `light` or `dark` |
| `oauth.loopbackPort` | desktop OAuth callback port (default 43110) |
| `updates.checkOnStart` | silently check for updates at startup (default `true`) |

Local state (offline store) lives next to the config as an H2 database.
Credentials are never committed or logged.

## Layout

```
com.kayde.quizrenderer
├─ App                  launcher (VERSION, startUi)
├─ cli                  CommandLine (--check, --selftest-*, --shot), DatabaseCheck,
│                       SelfTests, ScreenshotHarness
├─ core/config          AppConfig, .env importer
├─ core/db              Database (Hikari) + DAOs/mutations
├─ core/auth            scrypt, sessions, cuid2, handoff, desktop OAuth
├─ core/quiz            models, validator, scoring, shuffle, grades, expiry
├─ core/external        webhook delivery service
├─ core/offline         H2 local store + uplink/sync service
├─ core/update          GitHub release check and applier
├─ core/util            translit, prompt templates, JSON
└─ ui
   ├─ MainFrame         shell: sidebar + cards + menus + status bar
   ├─ LoginFrame        sign-in / register / guest / handoff
   ├─ AttemptFlow       opens the attempt window
   ├─ shell/            View, Navigator, Actions, AppMenuBar, Sidebar,
   │                    StatusBar, WindowState, UpdateController
   ├─ theme/            Palette, Typography, ThemeManager
   ├─ components/       TableView, Columns, TableRenderers, Panels, Labels,
   │                    Buttons, Dialogs, Pager, Badges, Tasks, MarkdownPane
   ├─ views/            one screen per destination (QuizzesView, DashboardView, …)
   │  └─ admin/          UsersView, SubjectsAdminView, GroupsAdminView,
   │                     AssignmentsAdminView
   ├─ attempt/          AttemptFrame, AttemptWorkspace, CoverPanel,
   │                    QuestionPanel, QuestionNavigator, QuizShortcuts,
   │                    AttemptSession, DraftSaver, AttemptSamples (harness)
   └─ answer/           AnswerEditors (one per question type), WrappingFlowLayout
```

Screens do not talk to each other. A screen asks the `Navigator` to move, and
`MainFrame` owns the `CardLayout`, the sidebar and the status bar. A new
destination is one `View` constant plus one factory method.

Layout and colour come from `ui/components/Panels` and `ui/theme`. A screen
declares `Panels.page()`, `Panels.header(...)` and a `TableView` — it does not
set fonts, borders or table column widths itself.

## Development harness

```bash
./gradlew run --args="--shot login"                 # build/shot-login.png
./gradlew run --args="--shot main:QUIZZES"          # a screen as a guest
./gradlew run --args="--shot main:DASHBOARD Administrator"

./gradlew run --args="--shot attempt:workspace"     # attempt screens from a quiz held in memory
./gradlew run --args="--shot attempt:cover:dark"    # cover | notes | workspace | all | all-end | results
                                                    # and :light | :dark | :windows for the theme
```

The `attempt:` screens need no database. They are built from the quiz in
`ui/attempt/AttemptSamples`, which has every question type, a hint, notes and
a time limit, so the whole attempt window can be checked without signing in.
`all` shows every question from the first, and `all-end` the same view
scrolled to the last, because a screen cannot hold a long quiz whole.

`--shot` opens the real window, waits for the asynchronous loads, and writes
the window to `build/shot-*.png`: the menu bar and the look-and-feel's title
bar are in the picture, the operating system's title bar is not. Screens
behind the sign-in need the word
after TARGET: it signs in a local stand-in administrator, and it must be one
word. When a target needs a user and none is given, the harness prints a note
and captures the screen it can show instead.
