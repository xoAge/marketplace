package io.github.xoage.marketplace.inventory;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.xoage.marketplace.inventory.support.TestJwt;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

class InventorySecurityApiTest extends AbstractIntegrationTest {

    static final String STOCK_PATH = "/api/v1/products/{id}/stock";

    @Autowired MockMvc mvc;

    @Test
    @DisplayName("PUT остатка без токена: 401")
    void updateStockWithoutTokenReturns401() throws Exception {
        mvc.perform(put(STOCK_PATH, UUID.randomUUID())
                        .contentType(APPLICATION_JSON).content("{\"total\":5}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("PUT остатка только со stock:read: 403")
    void updateStockWithReadScopeOnlyReturns403() throws Exception {
        mvc.perform(put(STOCK_PATH, UUID.randomUUID())
                        .with(TestJwt.as(TestJwt.BOB, "stock:read"))
                        .contentType(APPLICATION_JSON).content("{\"total\":5}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET остатка только со stock:write: 403")
    void readStockWithWriteScopeOnlyReturns403() throws Exception {
        mvc.perform(get(STOCK_PATH, UUID.randomUUID())
                        .with(TestJwt.as(TestJwt.BOB, "stock:write")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST confirm только со stock:read: 403")
    void confirmWithReadScopeOnlyReturns403() throws Exception {
        mvc.perform(post("/api/v1/reservations/{id}/confirm", UUID.randomUUID())
                        .with(TestJwt.as(TestJwt.BOB, "stock:read")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Неизвестный путь закрыт даже с токеном")
    void unknownPathIsDeniedEvenWithToken() throws Exception {
        mvc.perform(get("/internal/debug")
                        .with(TestJwt.as(TestJwt.BOB, "stock:read", "stock:write")))
                .andExpect(status().isForbidden());
    }
}
