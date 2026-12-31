package com.yourco.agro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.AuthDtos;
import com.yourco.agro.persistence.JpaSql;
import java.io.ByteArrayOutputStream;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import static org.assertj.core.api.Assertions.assertThat;

/** The servlet container applies the upload limit before any controller, so these cases need the real server. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PhotoUploadLimitPostgresTest {
  @LocalServerPort int port;
  @Autowired ObjectMapper json;
  @Autowired JpaSql queries;

  private final HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
  private final String email = "archivos-" + UUID.randomUUID() + "@example.com";
  private String csrfHeader;
  private String csrfToken;

  @BeforeEach
  void signIn() throws Exception {
    refreshCsrf();
    postJson("/auth/register", new AuthDtos.RegisterRequest("Archivos QA", email, "test-password-123"));
    postJson("/auth/login", new AuthDtos.LoginRequest(email, "test-password-123"));
    refreshCsrf();
  }

  @AfterEach
  void removeUser() {
    queries.execute("DELETE FROM app_user WHERE email = ?", email);
  }

  @ParameterizedTest
  @ValueSource(strings = {"/photos?inspectionId=1", "/inspections/1/laboratory-results/1/report"})
  void explainsTheLimitWhenTheFileIsTooLarge(String path) throws Exception {
    String boundary = "qa-boundary";
    var body = new ByteArrayOutputStream();
    body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"grande.pdf\"\r\n"
      + "Content-Type: application/pdf\r\n\r\n").getBytes(StandardCharsets.UTF_8));
    body.write(new byte[10 * 1024 * 1024 + 1]);
    body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
    var response = client.send(request(path).header("Content-Type", "multipart/form-data; boundary=" + boundary)
      .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build(), HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).as(response.body()).isEqualTo(413);
    assertThat(json.readTree(response.body()).path("detail").asText()).contains("10 MB");
  }

  private void refreshCsrf() throws Exception {
    var response = client.send(HttpRequest.newBuilder(uri("/auth/csrf")).GET().build(), HttpResponse.BodyHandlers.ofString());
    JsonNode token = json.readTree(response.body());
    csrfHeader = token.get("headerName").asText();
    csrfToken = token.get("token").asText();
  }

  private void postJson(String path, Object payload) throws Exception {
    var response = client.send(request(path).header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload))).build(), HttpResponse.BodyHandlers.ofString());
    assertThat(response.statusCode()).as(path).isBetween(200, 299);
  }

  private HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(uri(path)).header(csrfHeader, csrfToken);
  }

  private URI uri(String path) {
    return URI.create("http://127.0.0.1:" + port + "/api/v1" + path);
  }
}
