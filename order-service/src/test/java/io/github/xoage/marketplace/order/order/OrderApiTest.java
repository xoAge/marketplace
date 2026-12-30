package io.github.xoage.marketplace.order.order;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import org.springframework.test.web.servlet.MvcResult;

@AutoConfigureMockMvc
class OrderApiTest extends AbstractIntegrationTest {

    @Autowired MockMvc mvc;

    @Test
    @DisplayName("POST /orders: 202, Location и заказ в статусе NEW; GET по Location отдаёт его же")
    void createThenGet() throws Exception {
        String body = """
                {"customerId":"%s","currency":"RUB",
                 "items":[{"productId":"%s","quantity":2,"unitPrice":10.50}]}
                """.formatted(UUID.randomUUID(), UUID.randomUUID());

        MvcResult created = mvc.perform(post("/orders")
                        .with(TestJwt.as(TestJwt.ALICE, "orders:write"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Location", startsWith("/orders/")))
                .andExpect(content().string(containsString("\"status\":\"NEW\"")))
                .andReturn();

        mvc.perform(get(created.getResponse().getHeader("Location"))
                        .with(TestJwt.as(TestJwt.ALICE, "orders:read")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("\"currency\":\"RUB\"")));
    }

    @Test
    @DisplayName("Некорректное тело: 400")
    void invalidBodyReturns400() throws Exception {
        String body = """
                {"customerId":"%s","currency":"rub","items":[]}
                """.formatted(UUID.randomUUID());

        mvc.perform(post("/orders")
                        .with(TestJwt.as(TestJwt.ALICE, "orders:write"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Неизвестный заказ: 404")
    void unknownOrderReturns404() throws Exception {
        mvc.perform(get("/orders/" + UUID.randomUUID())
                        .with(TestJwt.as(TestJwt.ALICE, "orders:read")))
                .andExpect(status().isNotFound());
    }
}
