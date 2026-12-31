package io.github.xoage.marketplace.payment.account;

import io.github.xoage.marketplace.payment.TestcontainersConfiguration;
import io.github.xoage.marketplace.payment.support.TestJwt;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AccountApiTest {

    // Токен с правом читать и менять счета
    static final RequestPostProcessor TOKEN =
            TestJwt.as(TestJwt.ALICE, "payments:read", "payments:write");

    @Autowired
    MockMvc mvc;

    @Test
    void createsAccountWithZeroBalance() throws Exception {
        mvc.perform(post("/api/v1/accounts")
                        .with(TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"ownerId": "user-42", "currency": "RUB"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.balance").value("0.00"))
                .andExpect(jsonPath("$.currency").value("RUB"));
    }

    @Test
    void rejectsInvalidCurrencyWithProblemDetail() throws Exception {
        mvc.perform(post("/api/v1/accounts")
                        .with(TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"ownerId": "user-42", "currency": "rub"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("currency"));
    }

    @Test
    void returnsNotFoundForUnknownAccount() throws Exception {
        mvc.perform(get("/api/v1/accounts/{id}", UUID.randomUUID()).with(TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"))
                .andExpect(jsonPath("$.type").value("urn:problem:account-not-found"));
    }

    @Test
    void returnsBadRequestForMalformedId() throws Exception {
        mvc.perform(get("/api/v1/accounts/{id}", "not-a-uuid").with(TOKEN))
                .andExpect(status().isBadRequest());
    }
}