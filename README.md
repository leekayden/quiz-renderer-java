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

./gradlew jpackageInstaller    # Windows installer → build/installer/*.exe
./gradlew appUpdateZip         # Windows app-image ZIP → build/distributions/*.zip
```

## In-app updates

The installed Windows app silently checks GitHub Releases at startup and
provides a persistent update action in the sidebar and Help menu. Applying an
update requires confirmation; the app downloads the Windows app-image ZIP,
verifies GitHub's SHA-256 asset digest, then closes while a PowerShell helper
copies the files and relaunches it. Development runs do not apply updates.

The updater reads releases from `leekayden/quiz-renderer-java` without a
credential. **The repository and its release assets must be public** for
installed clients to reach GitHub's API. Pushing a `vMAJOR.MINOR.PATCH` tag
starts the Windows release workflow, which builds and attaches the versioned
app-image ZIP. The initial install remains the installer; later versions use
the in-app updater.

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
- **Results**: score, correct-answer count, grade and grade points,
  review list in attempt order, delivery status + return-to-app links for
  external quizzes, offline-sync notes.
- **History**: sortable attempt history (resume / review / abandoned states),
  full attempt review screens, dashboard tables for assignments and recent
  attempts, grading scale, and offline quiz access.
- **Authoring**: create/edit quizzes with live JSON validation, file
  import, group multi-select, access codes, feedback modes, delete +
  restore (expiry dates).
- **Admin**: users & roles, subjects CRUD, groups tree CRUD + membership
  management, assignments (quiz XOR group, optional, due dates).
- **Offline uplink**: register quizzes for offline use (server
  `UplinkEntry` + local H2 store), take them disconnected, sync attempts
  as `SYNCED_FROM_OFFLINE` with re-scoring when back online.
- **AI Generator**: builds the exact same prompt as the web app (schema
  spec bundled verbatim) with copy + open-in-ChatGPT/Gemini/Claude.
- **Docs**: bundled quiz-format + prompt documentation.
- **Webhooks**: signed `attempt.submitted` deliveries to source apps
  (HMAC-SHA256 over `timestamp.body`, retry with backoff, FAILED at 10
  attempts, batch retry) — identical scheme to the web app.
- **Theme**: platform-native light look-and-feel by default; optional FlatLaf
  dark mode (View → Dark theme).

## Shared-database contract

- Zero DDL: this app only issues DML against the Prisma-managed schema.
- `updatedAt` is stamped explicitly on every write (the column has no DB
  default; Prisma sets it client-side).
- DATETIME(3)/JSON/ENUM columns are written in the exact shapes the web
  app reads; ids are cuid-style strings.
- Scoring, feedback, shuffling, transliteration, grading and prompt
  templates are ports verified by unit tests against vectors generated
  from the web app's own code.

## Google OAuth bridge

The desktop client uses an RFC-8252-style loopback flow. It needs the
companion route from the web repo (branch **`desktop-oauth-bridge`** —
`app/desktop/oauth-callback/route.ts`): after the browser signs in, that
route stores a one-time code in the shared `Verification` table and
redirects to `http://127.0.0.1:<port>/callback`, which the desktop app
claims atomically. Merge/deploy that branch to enable the button.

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
├─ App                  entry point (--check / --selftest-auth / --selftest-dao)
├─ core/config          AppConfig, .env importer
├─ core/db              Database (Hikari) + DAOs/mutations
├─ core/auth            scrypt, sessions, cuid2, handoff, desktop OAuth
├─ core/quiz            models, validator, scoring, shuffle, grades, expiry
├─ core/external        webhook delivery service
├─ core/offline         H2 local store + uplink/sync service
├─ core/util            translit, prompt templates, JSON
└─ ui                   LoginFrame, MainFrame shell, views, editors, themes
```
