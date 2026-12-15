package mz.nodi;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.util.concurrent.atomic.AtomicLong;

@Component
class OperationsMetrics {
    private final JdbcClient db;
    private final AtomicLong active, pending, alerts, sampled;

    OperationsMetrics(MeterRegistry registry,JdbcClient db) {
        this.db=db;
        active=registry.gauge("nodi.trips.active",new AtomicLong());
        pending=registry.gauge("nodi.payments.pending",new AtomicLong());
        alerts=registry.gauge("nodi.sos.pending",new AtomicLong());
        sampled=registry.gauge("nodi.sample.epoch",new AtomicLong());
    }

    @Scheduled(fixedDelay=15000)
    public void sample() {
        db.sql("""
            SELECT (SELECT count(*) FROM trips WHERE status NOT IN ('COMPLETED','CANCELLED')),
                   (SELECT count(*) FROM payments WHERE paid_at IS NULL),
                   (SELECT count(*) FROM sos_events WHERE acknowledged_at IS NULL)
            """).query((r,i)->{
                active.set(r.getLong(1));
                pending.set(r.getLong(2));
                alerts.set(r.getLong(3));
                sampled.set(System.currentTimeMillis()/1000);
                return true;
            }).single();
    }
}
