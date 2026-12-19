package mz.nodi.billing;

import java.util.UUID;
import java.util.concurrent.*;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

@Component
final class Reconciliation {
    private final JdbcClient db;
    private final PaySuite gateway;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    Reconciliation(JdbcClient db, PaySuite gateway) {
        this.db=db;
        this.gateway=gateway;
    }
    @PostConstruct void start() {
        if (gateway.enabled()) worker.scheduleWithFixedDelay(this::check, 3, 3, TimeUnit.SECONDS);
    }
    @PreDestroy void stop() { worker.shutdownNow(); }

    record Pending(UUID reference, long gross, String method, String providerId) {}

    // Lease before remote I/O. Never block the dispatcher or hold a database lock over HTTP.
    void check() {
        try {
            db.sql("""
                UPDATE payments SET next_check=now()+interval '1 minute'
                WHERE trip_id=(SELECT trip_id FROM payments
                    WHERE NOT sandbox AND method<>'CASH' AND provider_id IS NOT NULL
                    AND paid_at IS NULL AND next_check<=now()
                    ORDER BY next_check LIMIT 1 FOR UPDATE SKIP LOCKED)
                RETURNING reference,gross,method,provider_id
                """).query(Pending.class).optional().ifPresent(p -> {
                    var order=new PaySuite.Order(p.reference(),p.gross(),p.method());
                    gateway.verify(order,p.providerId()).ifPresent(receipt ->
                        db.sql("""
                            UPDATE payments SET paid_at=now(),provider_receipt=?,next_check=NULL
                            WHERE reference=? AND provider_id=? AND paid_at IS NULL
                              AND gross=? AND method=? AND NOT sandbox
                            """).params(receipt,p.reference(),p.providerId(),p.gross(),p.method()).update());
                });
        } catch (RuntimeException error) {
            LoggerFactory.getLogger(Reconciliation.class).warn("Payment verification deferred [{}]",error.getClass().getSimpleName());
        }
    }
}
