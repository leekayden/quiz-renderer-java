# quiz-renderer-java

A Java Swing + FlatLaf desktop client for **Quiz Renderer**. It talks to the
Next.js web app's **API over HTTPS and nothing else**: it ships no database
driver, no password hasher and no secret, and the web app decides what each
signed-in user may do. The UI is a native desktop app (sidebar shell,
dialogs, tables/trees, a dedicated attempt window), not a port of the web UI.

## Quick start

Requirements: **JDK 21** (Adoptium on this machine) and nothing else — the
Gradle wrapper (`gradlew`) fetches Gradle itself.

```bash
# 1. Run. Nothing to configure: sign in with a web account, or browse as a
#    guest. (First run creates ~/.quiz-renderer-java/config.properties with
#    preferences only; see config.example.properties for its keys.)
./gradlew run

# 2. Headless sanity check: is the server answering?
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

The MSI is built from `packaging/wix/main.wxs`, which `gen_main_wxs.py` in
the same folder generates from the stock `main.wxs` inside JDK 21. The one
addition is the **Run Quiz Renderer** checkbox on the installer's last page.
After a Java update, regenerate the file from the new stock copy.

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

- **Auth**: email/password sent to the web app's sign-in route (the web app
  alone checks it), Google sign-in via a loopback browser bridge, guest mode.
  The session token the site issues is kept encrypted with Windows DPAPI
  (`core/api/SessionStore`); nothing else is stored. Admin roles are decided
  by the server, which refuses admin routes for everyone else. Accounts are
  created on the website.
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
  question loads. The server compares the code and holds the questions back
  until it is accepted; the code itself is only ever sent to an administrator.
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
  account, how the session was started (password, Google or a remembered
  token), when it started and expires, and the way out. Guests get the same
  page with a sign-in button.
- **Webhooks**: result deliveries to source apps are signed and sent by the
  web app when it records an attempt, from the desktop or the web. This app
  holds no webhook secret.
- **Theme**: one FlatLaf family for both light and dark (View → Dark
  theme), so control metrics, borders and focus rings stay identical when
  the theme switches. Colours and fonts come from `ui/theme` only.
- **Type**: fixed-width text — prompts, JSON, timers, scores and the code
  blocks in the documentation — is set in JetBrains Mono, bundled under
  `src/main/resources/fonts` together with its SIL Open Font License. Nothing
  has to be installed; an installed copy is used if the resource is missing.

## Server contract

- Every read and write is a call to the web app's API with the session as a
  bearer token (`core/api`). There is no database access anywhere.
- The server enforces every rule: who may edit a quiz (its creator or an
  admin), who may use the admin routes, who owns an attempt, and whether an
  access code has been accepted.
- The server scores submitted and synced attempts; the app shows the score it
  returns.
- Feedback, shuffling, transliteration, grading and prompt templates are
  ports verified by unit tests against vectors generated from the web app's
  own code.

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
4. The desktop app checks the state and swaps the code for a session token
   at `POST /api/desktop/session`. The server claims the code once, so it
   cannot be used again.

The web app needs `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` in its own
environment; they never reach this app.

## Configuration

`~/.quiz-renderer-java/config.properties` (gitignored; see
`config.example.properties`):

| key | purpose |
| --- | --- |
| `server.url` | the web app to talk to; unset means the live site (development only) |
| `theme` | `light`, `dark` or `windows` |
| `language` | `en`, `zh-CN`, `ru` or `ja` |
| `ui.tooltips` | show tooltips (default `false`) |
| `oauth.loopbackPort` | desktop OAuth callback port (default 43110) |
| `updates.checkOnStart` | silently check for updates at startup (default `true`) |

This file holds no secret. The only saved sign-in state is a session token
in `session.bin`, encrypted with Windows DPAPI under the user's account.
Versions before 0.2.0 kept a database password and webhook secrets in the
config file; the first run of a newer version deletes those keys. The
offline store lives next to it as an H2 database, with one row set per
account.

## Layout

```
com.kayde.quizrenderer
├─ App                  launcher (VERSION, startUi)
├─ cli                  CommandLine (--check, --shot), ApiCheck, ScreenshotHarness
├─ core/api             Api (HTTPS + bearer session), SessionStore (DPAPI),
│                       the data classes that call the server
├─ core/config          AppConfig (preferences only)
├─ core/auth            sign-in calls, desktop OAuth
├─ core/quiz            models, validator, scoring, shuffle, grades, expiry
├─ core/offline         H2 local store + uplink/sync service
├─ core/update          GitHub release check and applier
├─ core/util            translit, prompt templates, JSON
└─ ui
   ├─ MainFrame         shell: sidebar + cards + menus + status bar
   ├─ LoginFrame        sign-in / guest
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

The `attempt:` screens need no sign-in. They are built from the quiz in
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
