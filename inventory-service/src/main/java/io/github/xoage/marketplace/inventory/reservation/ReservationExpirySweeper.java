package io.github.xoage.marketplace.inventory.reservation;

import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Намеренно без @Transactional, каждый резерв снимается в своей короткой транзакции
 * (ReservationService.expire), поэтому сбой одного не откатывает остальные
 */
@Component
public class ReservationExpirySweeper {

    private static final Logger log = LoggerFactory.getLogger(ReservationExpirySweeper.class);

    private final ReservationService service;
    private final ReservationProperties props;

    public ReservationExpirySweeper(ReservationService service, ReservationProperties props) {
        this.service = service;
        this.props = props;
    }

    @Scheduled(fixedDelayString = "${inventory.reservation.sweep.interval:PT30S}")
    public void scheduled() {
        sweep();
    }

    /** Снимает все просроченные резервы и возвращает сколько снял именно этот вызов.*/
    public int sweep() {
        int expired = 0;
        while (true) {
            List<UUID> ids = service.findExpiredIds(props.sweep().batchSize());
            if (ids.isEmpty()) {
                break;
            }
            int progress = 0;
            for (UUID id : ids) {
                try {
                    if (service.expire(id)) {
                        progress++;
                    }
                } catch (RuntimeException e) {
                    // Транзакция откатилась, резерв остался RESERVED и повторится на следующем тике
                    log.error("Не удалось снять просроченный резерв {}", id, e);
                }
            }
            expired += progress;
            if (progress == 0) {
                break; // всё занято другими инстансами или падает, завершаем
            }
        }
        if (expired > 0) {
            log.info("Снято просроченных резервов: {}", expired);
        }
        return expired;
    }
}
