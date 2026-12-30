package io.github.xoage.marketplace.order.order;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.xoage.marketplace.order.AbstractIntegrationTest;
import io.github.xoage.marketplace.order.support.TestJwt;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
class OrderSecurityApiTest extends AbstractIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    @DisplayName("POST /orders без токена → 401")
    void createOrderWithoutTokenReturns401() throws Exception {
        mockMvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST /orders с одним orders:read → 403")
    void createOrderWithReadScopeOnlyReturns403() throws Exception {
        mockMvc.perform(post("/orders")
                        .with(TestJwt.as(TestJwt.ALICE, "orders:read"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /orders/{id} с одним orders:write → 403")
    void getOrderWithWriteScopeOnlyReturns403() throws Exception {
        mockMvc.perform(get("/orders/{id}", UUID.randomUUID())
                        .with(TestJwt.as(TestJwt.ALICE, "orders:write")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Неизвестный путь закрыт даже с токеном (denyAll)")
    void unknownPathIsDeniedEvenWithToken() throws Exception {
        mockMvc.perform(get("/internal/debug")
                        .with(TestJwt.as(TestJwt.ALICE, "orders:read", "orders:write")))
                .andExpect(status().isForbidden());
    }
}

