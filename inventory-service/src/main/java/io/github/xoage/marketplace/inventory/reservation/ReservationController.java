package io.github.xoage.marketplace.inventory.reservation;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reservations")
class ReservationController {

    private final ReservationService service;

    ReservationController(ReservationService service) {
        this.service = service;
    }

    /** 201 для нового резерва, 200 для повтора того же заказа */
    @PostMapping
    ResponseEntity<ReservationResponse> reserve(@Valid @RequestBody ReserveRequest request) {
        ReservationResult result = service.reserve(request.toCommand());
        ReservationResponse body = ReservationResponse.from(result.reservation());
        if (result.created()) {
            return ResponseEntity.created(URI.create("/api/v1/reservations/" + body.id())).body(body);
        }
        return ResponseEntity.ok(body);
    }

    @GetMapping("/{id}")
    ReservationResponse get(@PathVariable UUID id) {
        return ReservationResponse.from(service.get(id));
    }

    @PostMapping("/{id}/confirm")
    ReservationResponse confirm(@PathVariable UUID id) {
        return ReservationResponse.from(service.confirm(id));
    }

    @PostMapping("/{id}/release")
    ReservationResponse release(@PathVariable UUID id) {
        return ReservationResponse.from(service.release(id));
    }
}
