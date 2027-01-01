package com.yourco.agro.config;

import com.yourco.agro.auth.AuthController;
import com.yourco.agro.auth.UserService;
import com.yourco.agro.auth.UserSessions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@Import({SecurityConfig.class, UserSessions.class})
class SecurityConfigTest {
  @Autowired MockMvc mvc;
  @MockBean UserService users;

  @Test
  void webAppLoadsWithoutASession() throws Exception {
    mvc.perform(get("/")).andExpect(status().isOk()).andExpect(forwardedUrl("index.html"));
    mvc.perform(get("/index.html")).andExpect(status().isOk());
    // Allowed by security, although the test build has no such file.
    mvc.perform(get("/assets/missing.js")).andExpect(status().isNotFound());
  }

  @Test
  void apiAndOtherPathsStillRequireASession() throws Exception {
    mvc.perform(get("/api/v1/auth/me")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/v1/farms")).andExpect(status().isUnauthorized());
    mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
    mvc.perform(post("/assets/file.js")).andExpect(status().isForbidden());
  }
}
