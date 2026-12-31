package io.github.xoage.marketplace.payment.idempotency;

import com.jayway.jsonpath.JsonPath;
import io.github.xoage.marketplace.payment.TestcontainersConfiguration;
import io.github.xoage.marketplace.payment.support.TestJwt;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class IdempotencyApiTest {

    // Токен с правом читать и менять счета
    static final RequestPostProcessor TOKEN =
            TestJwt.as(TestJwt.ALICE, "payments:read", "payments:write");

    @Autowired
    MockMvc mvc;

    @Test
    void repeatWithSameKeyAppliesOnceAndReturnsSameResponse() throws Exception {
        String account = createWallet();
        String key = UUID.randomUUID().toString();

        MvcResult first = topup(account, "100.00", key)
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Idempotent-Replayed"))
                .andReturn();
        // "100" и "100.00" - один и тот же запрос
        MvcResult second = topup(account, "100", key)
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andReturn();

        assertThat(second.getResponse().getContentAsString())
                .isEqualTo(first.getResponse().getContentAsString());
        assertBalance(account, "100.00"); // начислено один раз
    }

    @Test
    void sameKeyWithDifferentBodyIsRejected() throws Exception {
        String account = createWallet();
        String key = UUID.randomUUID().toString();

        topup(account, "100.00", key).andExpect(status().isCreated());
        topup(account, "200.00", key)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));

        assertBalance(account, "100.00");
    }

    @Test
    void missingKeyIsRejected() throws Exception {
        String account = createWallet();
        mvc.perform(post("/api/v1/accounts/{id}/topups", account)
                        .with(TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":\"10.00\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"));
    }

    @Test
    void businessErrorDoesNotConsumeTheKey() throws Exception {
        String alice = createWallet();
        String bob = createWallet();
        String key = UUID.randomUUID().toString();

        // денег нет - 422, ключ не сохраняется (транзакция откатилась)
        transfer(alice, bob, "50.00", key)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"));

        topup(alice, "100.00", UUID.randomUUID().toString()).andExpect(status().isCreated());

        // тот же ключ и то же тело теперь выполняются по-настоящему
        transfer(alice, bob, "50.00", key)
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Idempotent-Replayed"));
        assertBalance(bob, "50.00");
    }

    // --- вспомогательные методы ---

    private String createWallet() throws Exception {
        String json = mvc.perform(post("/api/v1/accounts")
                        .with(TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerId\":\"u-" + UUID.randomUUID() + "\",\"currency\":\"RUB\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.id");
    }

    private ResultActions topup(String accountId, String amount, String key) throws Exception {
        return mvc.perform(post("/api/v1/accounts/{id}/topups", accountId)
                .with(TOKEN)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":\"" + amount + "\"}"));
    }

    private ResultActions transfer(String from, String to, String amount, String key) throws Exception {
        return mvc.perform(post("/api/v1/transfers")
                .with(TOKEN)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fromAccountId\":\"" + from + "\",\"toAccountId\":\"" + to
                        + "\",\"amount\":\"" + amount + "\"}"));
    }

    private void assertBalance(String accountId, String expected) throws Exception {
        mvc.perform(get("/api/v1/accounts/{id}", accountId).with(TOKEN))
                .andExpect(jsonPath("$.balance").value(expected));
    }
}