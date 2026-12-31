package io.github.xoage.marketplace.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.xoage.marketplace.inventory.support.TestJwt;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

class ReservationApiTest extends AbstractIntegrationTest {

    static final UUID P1 = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    static final UUID P2 = UUID.fromString("00000000-0000-0000-0000-0000000000a2");

    // Токен с правом читать и менять остатки и резервы
    static final RequestPostProcessor TOKEN = TestJwt.as(TestJwt.BOB, "stock:read", "stock:write");

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;

    @BeforeEach
    void clean() {
        jdbc.sql("TRUNCATE reservation_items, reservations, stock").update();
    }

    @Test
    void setStockReturnsTotalReservedAndAvailable() throws Exception {
        mvc.perform(put("/api/v1/products/{id}/stock", P1).with(TOKEN)
                        .contentType(APPLICATION_JSON).content("{\"total\": 10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(P1.toString()))
                .andExpect(jsonPath("$.total").value(10))
                .andExpect(jsonPath("$.reserved").value(0))
                .andExpect(jsonPath("$.available").value(10));
    }

    @Test
    void reserveCreatesThenRepeatReturnsSameWith200() throws Exception {
        setStock(P1, 10);
        UUID order = UUID.randomUUID();

        reserve(order, P1, 3)
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andExpect(jsonPath("$.items[0].quantity").value(3));
        reserve(order, P1, 3).andExpect(status().isOk());

        assertThat(reserved(P1)).isEqualTo(3);
        assertThat(count("reservations")).isEqualTo(1);
    }

    @Test
    void insufficientStockReturns422WithCodeAndChangesNothing() throws Exception {
        setStock(P1, 2);

        reserve(UUID.randomUUID(), P1, 3)
                .andExpect(status().is(422))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"))
                .andExpect(jsonPath("$.type").value("urn:problem:insufficient-stock"))
                .andExpect(jsonPath("$.instance").value("/api/v1/reservations"));

        assertThat(reserved(P1)).isZero();
        assertThat(count("reservations")).isZero();
    }

    @Test
    void sameOrderWithDifferentLinesReturns409() throws Exception {
        setStock(P1, 10);
        UUID order = UUID.randomUUID();
        reserve(order, P1, 3).andExpect(status().isCreated());

        reserve(order, P1, 4)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_ALREADY_RESERVED"));
        assertThat(reserved(P1)).isEqualTo(3);
    }

    @Test
    void unknownProductReturns404() throws Exception {
        reserve(UUID.randomUUID(), P1, 1)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    void invalidBodyReturns400WithFieldErrors() throws Exception {
        mvc.perform(post("/api/v1/reservations").with(TOKEN).contentType(APPLICATION_JSON)
                        .content("{\"orderId\":\"" + UUID.randomUUID() + "\",\"items\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors").isNotEmpty());

        reserve(UUID.randomUUID(), P1, 0)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void malformedUuidInPathAndBrokenJsonReturn400WithCode() throws Exception {
        mvc.perform(get("/api/v1/reservations/not-a-uuid").with(TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        mvc.perform(post("/api/v1/reservations").with(TOKEN).contentType(APPLICATION_JSON).content("{broken"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void unknownReservationReturns404() throws Exception {
        mvc.perform(post("/api/v1/reservations/{id}/confirm", UUID.randomUUID()).with(TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESERVATION_NOT_FOUND"));
    }

    @Test
    void confirmWritesOffStockAndRepeatIsIdempotent() throws Exception {
        setStock(P1, 10);
        setStock(P2, 5);
        UUID id = reserveTwo(UUID.randomUUID());

        mvc.perform(post("/api/v1/reservations/{id}/confirm", id).with(TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        mvc.perform(post("/api/v1/reservations/{id}/confirm", id).with(TOKEN))
                .andExpect(status().isOk());

        // Списано ровно один раз: total уменьшился, reserved обнулился
        assertThat(total(P1)).isEqualTo(7);
        assertThat(reserved(P1)).isZero();
        assertThat(total(P2)).isEqualTo(3);
        assertThat(reserved(P2)).isZero();
    }

    @Test
    void releaseFreesStockAndRepeatIsIdempotent() throws Exception {
        setStock(P1, 10);
        setStock(P2, 5);
        UUID id = reserveTwo(UUID.randomUUID());

        mvc.perform(post("/api/v1/reservations/{id}/release", id).with(TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"));
        mvc.perform(post("/api/v1/reservations/{id}/release", id).with(TOKEN))
                .andExpect(status().isOk());

        assertThat(total(P1)).isEqualTo(10);
        assertThat(reserved(P1)).isZero();
        assertThat(reserved(P2)).isZero();
    }

    @Test
    void confirmAfterReleaseAndReleaseAfterConfirmAreConflicts() throws Exception {
        setStock(P1, 10);
        UUID released = reserveOne(UUID.randomUUID(), 2);
        UUID confirmed = reserveOne(UUID.randomUUID(), 3);

        mvc.perform(post("/api/v1/reservations/{id}/release", released).with(TOKEN))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/reservations/{id}/confirm", confirmed).with(TOKEN))
                .andExpect(status().isOk());

        mvc.perform(post("/api/v1/reservations/{id}/confirm", released).with(TOKEN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_RESERVATION_STATE"));
        mvc.perform(post("/api/v1/reservations/{id}/release", confirmed).with(TOKEN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_RESERVATION_STATE"));

        assertThat(total(P1)).isEqualTo(7);
        assertThat(reserved(P1)).isZero();
    }

    @Test
    void confirmAfterTtlIsRejectedButReleaseStillWorks() throws Exception {
        setStock(P1, 10);
        UUID id = reserveOne(UUID.randomUUID(), 4);
        jdbc.sql("UPDATE reservations SET expires_at = now() - interval '1 hour' WHERE id = :id")
                .param("id", id).update();

        mvc.perform(post("/api/v1/reservations/{id}/confirm", id).with(TOKEN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESERVATION_EXPIRED"));
        assertThat(reserved(P1)).isEqualTo(4);
        assertThat(total(P1)).isEqualTo(10);

        mvc.perform(post("/api/v1/reservations/{id}/release", id).with(TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"));
        assertThat(reserved(P1)).isZero();
    }

    // ---- помощники ----

    private void setStock(UUID product, int total) throws Exception {
        mvc.perform(put("/api/v1/products/{id}/stock", product).with(TOKEN)
                        .contentType(APPLICATION_JSON)
                        .content("{\"total\": " + total + "}"))
                .andExpect(status().isOk());
    }

    private ResultActions reserve(UUID order, UUID product, int quantity) throws Exception {
        String body = "{\"orderId\":\"%s\",\"items\":[{\"productId\":\"%s\",\"quantity\":%d}]}"
                .formatted(order, product, quantity);
        return mvc.perform(post("/api/v1/reservations").with(TOKEN)
                .contentType(APPLICATION_JSON).content(body));
    }

    private UUID reserveOne(UUID order, int quantity) throws Exception {
        reserve(order, P1, quantity).andExpect(status().isCreated());
        return reservationId(order);
    }

    private UUID reserveTwo(UUID order) throws Exception {
        String body = ("{\"orderId\":\"%s\",\"items\":[{\"productId\":\"%s\",\"quantity\":3},"
                + "{\"productId\":\"%s\",\"quantity\":2}]}").formatted(order, P1, P2);
        mvc.perform(post("/api/v1/reservations").with(TOKEN).contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        return reservationId(order);
    }

    private UUID reservationId(UUID order) {
        return jdbc.sql("SELECT id FROM reservations WHERE order_id = :o")
                .param("o", order).query(UUID.class).single();
    }

    private int total(UUID product) {
        return jdbc.sql("SELECT total FROM stock WHERE product_id = :p")
                .param("p", product).query(Integer.class).single();
    }

    private int reserved(UUID product) {
        return jdbc.sql("SELECT reserved FROM stock WHERE product_id = :p")
                .param("p", product).query(Integer.class).single();
    }

    private int count(String table) {
        return jdbc.sql("SELECT count(*) FROM " + table).query(Integer.class).single();
    }
}