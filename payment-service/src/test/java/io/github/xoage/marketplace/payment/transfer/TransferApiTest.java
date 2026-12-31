package io.github.xoage.marketplace.payment.transfer;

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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TransferApiTest {

    private static final String SYSTEM_ID = "00000000-0000-0000-0000-000000000001";

    // Токен с правом читать и менять счета
    static final RequestPostProcessor TOKEN =
            TestJwt.as(TestJwt.ALICE, "payments:read", "payments:write");

    @Autowired
    MockMvc mvc;

    @Test
    void topupAndTransferMoveMoneyAndWriteLedger() throws Exception {
        String alice = createWallet("alice");
        String bob = createWallet("bob");

        topup(alice, "500.00").andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("TOPUP"))
                .andExpect(jsonPath("$.amount").value("500.00"));
        transfer(alice, bob, "120.50").andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("TRANSFER"));

        mvc.perform(get("/api/v1/accounts/{id}", alice).with(TOKEN))
                .andExpect(jsonPath("$.balance").value("379.50"));
        mvc.perform(get("/api/v1/accounts/{id}", bob).with(TOKEN))
                .andExpect(jsonPath("$.balance").value("120.50"));

        // история: новые записи первыми
        mvc.perform(get("/api/v1/accounts/{id}/entries", alice).with(TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].direction").value("DEBIT"))
                .andExpect(jsonPath("$.items[0].balanceAfter").value("379.50"))
                .andExpect(jsonPath("$.items[1].direction").value("CREDIT"))
                .andExpect(jsonPath("$.nextBefore").doesNotExist());

        // пагинация: limit=1 даёт курсор следующей страницы
        mvc.perform(get("/api/v1/accounts/{id}/entries?limit=1", alice).with(TOKEN))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.nextBefore").isNumber());
    }

    @Test
    void rejectsTransferWithInsufficientFundsAndKeepsBalances() throws Exception {
        String alice = createWallet("alice2");
        String bob = createWallet("bob2");
        topup(alice, "50.00").andExpect(status().isCreated());

        transfer(alice, bob, "50.01").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"));

        mvc.perform(get("/api/v1/accounts/{id}", alice).with(TOKEN))
                .andExpect(jsonPath("$.balance").value("50.00"));
        mvc.perform(get("/api/v1/accounts/{id}", bob).with(TOKEN))
                .andExpect(jsonPath("$.balance").value("0.00"));
    }

    @Test
    void rejectsTransferToSameAccountAndToSystemAccount() throws Exception {
        String alice = createWallet("alice3");
        topup(alice, "10.00").andExpect(status().isCreated());

        transfer(alice, alice, "1.00").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SAME_ACCOUNT"));
        transfer(alice, SYSTEM_ID, "1.00").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_ACCOUNT_TYPE"));
    }

    @Test
    void rejectsNonPositiveAmountsAndTooManyDecimals() throws Exception {
        String alice = createWallet("alice4");
        topup(alice, "0.00").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        topup(alice, "1.005").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    // --- вспомогательные методы ---

    private String createWallet(String owner) throws Exception {
        String json = mvc.perform(post("/api/v1/accounts")
                        .with(TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerId\":\"" + owner + "\",\"currency\":\"RUB\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.id");
    }

    private ResultActions topup(String accountId, String amount) throws Exception {
        return mvc.perform(post("/api/v1/accounts/{id}/topups", accountId)
                .with(TOKEN)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":\"" + amount + "\"}"));
    }

    private ResultActions transfer(String from, String to, String amount) throws Exception {
        return mvc.perform(post("/api/v1/transfers")
                .with(TOKEN)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fromAccountId\":\"" + from + "\",\"toAccountId\":\"" + to
                        + "\",\"amount\":\"" + amount + "\"}"));
    }
}