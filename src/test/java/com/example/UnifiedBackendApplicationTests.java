package com.example;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Starts the whole application (no database needed: MongoDB connects lazily) and checks
 * that the Buy Together module lives under /buy-together without changing the other modules.
 */
@SpringBootTest(properties = {"spring.data.mongodb.auto-index-creation=false", "user-service.jwt.generate-if-missing=true"})
@AutoConfigureMockMvc
class UnifiedBackendApplicationTests {

    @Autowired
    private MockMvc mvc;

    @Test
    void existingEndpointsAreNotAffectedByBuyTogetherSecurity() throws Exception {
        mvc.perform(get("/api/hello"))
                .andExpect(status().isOk())
                .andExpect(content().string("Hello World"));
    }

    @Test
    void buyTogetherEndpointsAreServedUnderTheirPrefix() throws Exception {
        mvc.perform(get("/buy-together/api/brands"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").exists());

        // Without the prefix the module must not answer (the exact error code comes from the host app)
        mvc.perform(get("/api/brands"))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotEqualTo(200));
    }

    @Test
    void buyTogetherProtectedEndpointsNeedLogin() throws Exception {
        mvc.perform(post("/buy-together/api/groups").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void buyTogetherErrorsKeepTheirOwnFormat() throws Exception {
        mvc.perform(post("/buy-together/api/auth/otp/send").contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PHONE"));
    }

    @Test
    void buyTogetherEmailLoginIsReachable() throws Exception {
        mvc.perform(post("/buy-together/api/auth/email/send").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"not-an-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_EMAIL"));
    }

    @Test
    void buyTogetherGoogleLoginIsOffWithoutClientId() throws Exception {
        mvc.perform(post("/buy-together/api/auth/google").contentType(MediaType.APPLICATION_JSON).content("{\"credential\":\"x\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("GOOGLE_LOGIN_DISABLED"));
    }

    @Test
    void publishesThePublicKeyForCheckingTokens() throws Exception {
        mvc.perform(get("/.well-known/jwks.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keys[0].kty").value("RSA"))
                .andExpect(jsonPath("$.keys[0].alg").value("RS256"));
    }

    @Test
    void profileNeedsALogin() throws Exception {
        mvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void newLoginValidatesItsInput() throws Exception {
        mvc.perform(post("/api/users/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"not-an-email\",\"password\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void loginOptionsAndAccountEndpointsAreWired() throws Exception {
        mvc.perform(get("/api/users/auth/options"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.google").value(false));
        mvc.perform(post("/api/users/auth/otp/send").contentType(MediaType.APPLICATION_JSON).content("{\"channel\":\"fax\",\"destination\":\"x\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/users/auth/google").contentType(MediaType.APPLICATION_JSON).content("{\"credential\":\"x\"}"))
                .andExpect(status().isServiceUnavailable());
        mvc.perform(post("/api/users/auth/verify-email/send"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void templateAdminIsOffWithoutAnAdminKey() throws Exception {
        mvc.perform(get("/api/outreach/templates").header("X-Admin-Key", "guess"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void editingAStoryNeedsALogin() throws Exception {
        mvc.perform(put("/blogs/any-id").contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"x\",\"content\":\"y\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(put("/blogs/any-id").header("Authorization", "Bearer forged").contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"x\",\"content\":\"y\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void sharingEndpointsNeedALogin() throws Exception {
        mvc.perform(get("/blogs/shared-with-me")).andExpect(status().isUnauthorized());
        mvc.perform(post("/invites/some-token/accept")).andExpect(status().isUnauthorized());
    }

    @Test
    void deletingAStoryNeedsALogin() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/blogs/some-id"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void companySearchNeedsTheAdminKeyAndThePageIsServed() throws Exception {
        mvc.perform(get("/api/contacts/companies").header("X-Admin-Key", "wrong-key"))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus()).isIn(401, 503));
        mvc.perform(get("/contacts"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl("/contacts/index.html"));
    }

    @Test
    void jobsNeedTheAdminKey() throws Exception {
        mvc.perform(get("/api/jobs").header("X-Admin-Key", "wrong-key"))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus()).isIn(401, 503));
        mvc.perform(post("/api/jobs/search/run").contentType("application/json").content("{\"query\":\"java\"}"))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus()).isIn(401, 503));
    }

    @Test
    void coldEmailRunNeedsTheKey() throws Exception {
        mvc.perform(post("/api/cold-email/run").header("X-Admin-Key", "wrong"))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus()).isIn(401, 503));
    }

    @Test
    void imageUploadLinkNeedsALogin() throws Exception {
        mvc.perform(post("/blogs/images/upload-url").contentType("application/json").content("{\"contentType\":\"image/png\",\"size\":10}"))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus()).isEqualTo(401));
    }
}
