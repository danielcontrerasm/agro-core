package com.yourco.agro;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.persistence.JpaSql;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

/** Uses real cookies and server sessions, because MockMvc hands the same session object to every request. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuthPasswordPostgresTest {
  private static final String OLD_PASSWORD = "old-password-123";
  private static final String NEW_PASSWORD = "new-password-456";

  @LocalServerPort int port;
  @Autowired ObjectMapper json;
  @Autowired JpaSql queries;
  @SpyBean UserService users;

  private String email;

  @BeforeEach
  void registerPerson() {
    email = register();
  }

  @Test
  void changePasswordKeepsThisSessionAndClosesTheOthersOfThePerson() throws Exception {
    var current = signIn(email, OLD_PASSWORD);
    var phone = signIn(email, OLD_PASSWORD);
    var someoneElse = signIn(register(), OLD_PASSWORD);
    String previousSession = current.sessionId();
    String previousToken = current.csrfToken();

    assertThat(current.changePassword(OLD_PASSWORD, NEW_PASSWORD).statusCode()).isEqualTo(204);

    assertThat(current.profileStatus()).isEqualTo(200);
    assertThat(current.sessionId()).isNotEqualTo(previousSession);
    assertThat(current.send("POST", "/auth/logout", null, previousToken).statusCode()).isEqualTo(403);
    assertThat(phone.profileStatus()).isEqualTo(401);
    assertThat(someoneElse.profileStatus()).isEqualTo(200);
    assertThat(new Browser().login(email, OLD_PASSWORD).statusCode()).isEqualTo(401);
    // The closed session can sign in again from the same browser.
    assertThat(phone.login(email, NEW_PASSWORD).statusCode()).isEqualTo(200);
    assertThat(phone.profileStatus()).isEqualTo(200);
  }

  @Test
  void changePasswordRejectsInvalidRequestsAndChangesNothing() throws Exception {
    var current = signIn(email, OLD_PASSWORD);
    var phone = signIn(email, OLD_PASSWORD);
    String hash = passwordHash();

    var wrongPassword = current.changePassword("wrong-password-1", NEW_PASSWORD);
    assertThat(wrongPassword.statusCode()).isEqualTo(400);
    assertThat(json.readTree(wrongPassword.body()).get("detail").asText()).isEqualTo("La contraseña actual no es correcta");
    assertThat(current.changePassword(OLD_PASSWORD, OLD_PASSWORD).statusCode()).isEqualTo(400);
    assertThat(current.changePassword(OLD_PASSWORD, "a".repeat(11)).statusCode()).isEqualTo(400);
    assertThat(current.changePassword(OLD_PASSWORD, "a".repeat(65)).statusCode()).isEqualTo(400);
    assertThat(current.changePassword(OLD_PASSWORD, "ñ".repeat(37)).statusCode()).isEqualTo(400);
    assertThat(current.changePassword("", NEW_PASSWORD).statusCode()).isEqualTo(400);
    assertThat(current.send("PUT", "/auth/password", passwords(OLD_PASSWORD, NEW_PASSWORD), "forged").statusCode()).isEqualTo(403);
    assertThat(new Browser().changePassword(OLD_PASSWORD, NEW_PASSWORD).statusCode()).isEqualTo(401);

    assertThat(passwordHash()).isEqualTo(hash);
    assertThat(current.profileStatus()).isEqualTo(200);
    assertThat(phone.profileStatus()).isEqualTo(200);
  }

  @Test
  void changePasswordAcceptsTheShortestAndTheLongestPassword() throws Exception {
    var current = signIn(email, OLD_PASSWORD);
    String shortest = "a".repeat(12);
    String longest = "ñ".repeat(8) + "b".repeat(56);

    assertThat(current.changePassword(OLD_PASSWORD, shortest).statusCode()).isEqualTo(204);
    assertThat(current.changePassword(shortest, longest).statusCode()).isEqualTo(204);

    assertThat(current.profileStatus()).isEqualTo(200);
    assertThat(new Browser().login(email, longest).statusCode()).isEqualTo(200);
    assertThat(new Browser().login(email, shortest).statusCode()).isEqualTo(401);
  }

  @Test
  void onlyOneOfTwoSimultaneousChangesIsApplied() throws Exception {
    var first = signIn(email, OLD_PASSWORD);
    var second = signIn(email, OLD_PASSWORD);
    var workers = Executors.newFixedThreadPool(2);
    try {
      var results = workers.invokeAll(List.<Callable<Integer>>of(
        () -> first.changePassword(OLD_PASSWORD, NEW_PASSWORD).statusCode(),
        () -> second.changePassword(OLD_PASSWORD, "other-password-789").statusCode()), 30, TimeUnit.SECONDS);
      var statuses = List.of(results.get(0).get(), results.get(1).get());
      assertThat(statuses).containsOnlyOnce(204);
      String saved = statuses.get(0) == 204 ? NEW_PASSWORD : "other-password-789";
      assertThat(new Browser().login(email, saved).statusCode()).isEqualTo(200);
      var winner = statuses.get(0) == 204 ? first : second;
      var loser = winner == first ? second : first;
      assertThat(winner.profileStatus()).isEqualTo(200);
      assertThat(loser.profileStatus()).isEqualTo(401);
    } finally {
      workers.shutdownNow();
    }
  }

  @Test
  void loginThatCheckedTheOldPasswordDuringTheChangeGetsNoSession() throws Exception {
    var current = signIn(email, OLD_PASSWORD);
    var invalidLogin = new Browser().login(email, "wrong-password-1");
    var changes = new AtomicBoolean(true);
    doAnswer(invocation -> {
      var account = invocation.callRealMethod();
      if (changes.getAndSet(false)) {
        assertThat(current.changePassword(OLD_PASSWORD, NEW_PASSWORD).statusCode()).isEqualTo(204);
      }
      return account;
    }).when(users).authenticate(any());

    var late = new Browser();
    var response = late.login(email, OLD_PASSWORD);
    assertThat(response.statusCode()).isEqualTo(401);
    assertThat(json.readTree(response.body()).get("error")).isEqualTo(json.readTree(invalidLogin.body()).get("error"));
    assertThat(late.profileStatus()).isEqualTo(401);
    assertThat(late.login(email, NEW_PASSWORD).statusCode()).isEqualTo(200);
    assertThat(current.profileStatus()).isEqualTo(200);
  }

  private String register() {
    return users.register(new AuthDtos.RegisterRequest("Persona QA", UUID.randomUUID() + "@example.com", OLD_PASSWORD)).email();
  }

  private String passwordHash() {
    return queries.value("SELECT password_hash FROM app_user WHERE email=?", String.class, email);
  }

  private Browser signIn(String address, String password) throws Exception {
    var browser = new Browser();
    assertThat(browser.login(address, password).statusCode()).isEqualTo(200);
    return browser;
  }

  private static Map<String, String> passwords(String current, String replacement) {
    return Map.of("currentPassword", current, "newPassword", replacement);
  }

  private final class Browser {
    private final CookieManager cookies = new CookieManager();
    private final HttpClient client = HttpClient.newBuilder().cookieHandler(cookies).build();

    private HttpResponse<String> login(String address, String password) throws Exception {
      return send("POST", "/auth/login", Map.of("email", address, "password", password), csrfToken());
    }

    private HttpResponse<String> changePassword(String current, String replacement) throws Exception {
      return send("PUT", "/auth/password", passwords(current, replacement), csrfToken());
    }

    private int profileStatus() throws Exception {
      return send("GET", "/auth/me", null, null).statusCode();
    }

    private String csrfToken() throws Exception {
      return json.readTree(send("GET", "/auth/csrf", null, null).body()).get("token").asText();
    }

    private String sessionId() {
      return cookies.getCookieStore().getCookies().stream().filter(cookie -> cookie.getName().equals("JSESSIONID"))
        .findFirst().orElseThrow().getValue();
    }

    private HttpResponse<String> send(String method, String path, Object body, String token) throws Exception {
      var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + path))
        .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
          : HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(body)));
      if (body != null) request.header("Content-Type", "application/json");
      if (token != null) request.header("X-CSRF-TOKEN", token);
      return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
  }
}
