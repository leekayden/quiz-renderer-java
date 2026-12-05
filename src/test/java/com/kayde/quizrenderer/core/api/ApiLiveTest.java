package com.kayde.quizrenderer.core.api;

import com.kayde.quizrenderer.core.auth.AuthService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Opt-in live test of the real desktop client against a running web app.
 * Skipped unless {@code QUIZ_RENDERER_LIVE_TEST} is set to a sign-up password
 * to use; the server comes from {@code QUIZ_RENDERER_SERVER_URL}. It creates
 * a throwaway account and signs it out again.
 */
@EnabledIfEnvironmentVariable(named = "QUIZ_RENDERER_LIVE_TEST", matches = ".+")
class ApiLiveTest {

    @Test
    void desktopClientSignsInReadsAndSignsOut() throws Exception {
        String baseUrl = System.getenv("QUIZ_RENDERER_SERVER_URL");
        String password = System.getenv("QUIZ_RENDERER_LIVE_TEST");
        String email = "qr-live-" + java.util.UUID.randomUUID() + "@example.com";
        assertThat(baseUrl).isNotBlank();

        // 1. No session: guest reads work, admin reads are refused.
        assertThat(Api.baseUrl()).isEqualTo(baseUrl);
        try {
            assertThat(Api.get("/api/subjects").isArray()).isTrue();
        } catch (ApiException e) {
            throw new AssertionError("GET /api/subjects failed: status " + e.status() + " message " + e.getMessage()
                    + " cause " + e.getCause(), e);
        }
        assertThat(new QuizDao().counts(null, null, null, true).active()).isGreaterThanOrEqualTo(0);
        assertThat(new QuizDao().page(new QuizDao.Filters(null, null, null,
                QuizDao.Status.ACTIVE, 1, 5, true)).rows()).isNotNull();
        assertThat(new LookupDao().subjects()).isNotNull();
        try {
            new AdminDaos().users();
            throw new AssertionError("admin read must be refused for a guest");
        } catch (ApiException e) {
            assertThat(e.status()).isEqualTo(403);
        }

        // 2. Sign up straight at the auth route (no account-creation in the app).
        HttpRequest signUp = HttpRequest.newBuilder(URI.create(baseUrl + "/api/auth/sign-up/email"))
                .header("Content-Type", "application/json")
                .header("Origin", baseUrl)
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"name\":\"QR Live Test\",\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .build();
        assertThat(java.net.http.HttpClient.newBuilder()
                .version(java.net.http.HttpClient.Version.HTTP_1_1).build()
                .send(signUp, HttpResponse.BodyHandlers.discarding())
                .statusCode()).isEqualTo(200);

        // 3. The app's own sign-in, with a wrong password first.
        AuthService auth = new AuthService();
        assertThat(auth.login(email, "wrong-password").success()).isFalse();
        AuthService.LoginResult login = auth.login(email, password);
        assertThat(login.success()).as(login.error()).isTrue();
        assertThat(login.user().email()).isEqualTo(email);
        assertThat(login.user().isAdmin()).isFalse();

        // 4. The session is on disk encrypted, and restores as if after a restart.
        assertThat(SessionStore.token()).isNotBlank();
        AuthService afterRestart = new AuthService();
        AuthService.LoginResult restored = afterRestart.tryRestoreSession();
        assertThat(restored.success()).isTrue();
        assertThat(restored.user().id()).isEqualTo(login.user().id());
        assertThat(afterRestart.sessionInfo()).isNotNull();

        // 5. Signed-in reads through the real client classes.
        assertThat(new AssignmentDao().forUser(login.user().id())).isEmpty();
        assertThat(new AttemptDao().listForUser(login.user().id(), 10)).isEmpty();
        assertThat(new com.kayde.quizrenderer.core.offline.UplinkService().eligibleQuizzes()).isNotNull();

        // 6. A quiz of this user's own: create, read, lock, then remove.
        QuizMutations mutations = new QuizMutations();
        String json = "{\"title\":\"QR live test\",\"questions\":[{\"id\":\"q1\",\"type\":\"single\","
                + "\"text\":\"Pick\",\"options\":[{\"id\":\"a\",\"label\":\"A\"},{\"id\":\"b\",\"label\":\"B\"}],"
                + "\"answer\":\"a\"}]}";
        String quizId = mutations.create(login.user().id(), new QuizMutations.CreateInput(
                "QR live test", null, null, json, "IMMEDIATE", false, null, null, null));
        QuizDao.QuizDetail mine = new QuizDao().findDetail(quizId);
        assertThat(mine.row().canManage()).isTrue();
        assertThat(mine.unlocked()).isTrue();

        mutations.update(quizId, new QuizMutations.UpdateInput(
                null, null, null, null, null, null, "4321", null));
        QuizDao.QuizDetail locked = new QuizDao().findDetail(quizId);
        // The app is never told the code, and the questions are held back.
        assertThat(locked.row().accessCode()).isNull();
        assertThat(locked.row().locked()).isTrue();
        assertThat(locked.unlocked()).isFalse();
        assertThat(locked.jsonContent()).isNull();

        QuizDao quizzes = new QuizDao();
        assertThat(quizzes.unlock(quizId, "0000")).isFalse();
        assertThat(quizzes.unlock(quizId, "4321")).isTrue();
        QuizDao.QuizDetail opened = quizzes.findDetail(quizId);
        assertThat(opened.unlocked()).isTrue();
        // Not just parsed: the questions themselves must be there.
        assertThat(opened.quizJson().questions()).hasSize(1);

        // An access code the caller cannot see is left alone on a later edit.
        mutations.update(quizId, new QuizMutations.UpdateInput(
                "QR live test renamed", null, null, null, null, null, "", null));
        assertThat(new QuizDao().findDetail(quizId).row().title()).isEqualTo("QR live test renamed");

        mutations.delete(quizId);
        assertThat(new QuizDao().findDetail(quizId)).isNull();

        // 7. Sign out: the stored session is gone and no longer accepted.
        auth.logout();
        assertThat(SessionStore.token()).isNull();
        assertThat(auth.tryRestoreSession().success()).isFalse();
    }
}
