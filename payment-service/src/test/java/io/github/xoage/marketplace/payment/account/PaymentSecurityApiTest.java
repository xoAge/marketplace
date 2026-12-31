package io.github.xoage.marketplace.payment.account;

import io.github.xoage.marketplace.payment.TestcontainersConfiguration;
import io.github.xoage.marketplace.payment.support.TestJwt;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PaymentSecurityApiTest {

    @Autowired
    MockMvc mvc;

    @Test
    @DisplayName("POST перевода без токена: 401")
    void transferWithoutTokenReturns401() throws Exception {
        mvc.perform(post("/api/v1/transfers")
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST перевода только с payments:read: 403")
    void transferWithReadScopeOnlyReturns403() throws Exception {
        mvc.perform(post("/api/v1/transfers")
                        .with(TestJwt.as(TestJwt.ALICE, "payments:read"))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET счёта только с payments:write: 403")
    void getAccountWithWriteScopeOnlyReturns403() throws Exception {
        mvc.perform(get("/api/v1/accounts/{id}", UUID.randomUUID())
                        .with(TestJwt.as(TestJwt.ALICE, "payments:write")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Неизвестный путь закрыт даже с токеном")
    void unknownPathIsDeniedEvenWithToken() throws Exception {
        mvc.perform(get("/internal/debug")
                        .with(TestJwt.as(TestJwt.ALICE, "payments:read", "payments:write")))
                .andExpect(status().isForbidden());
    }
}