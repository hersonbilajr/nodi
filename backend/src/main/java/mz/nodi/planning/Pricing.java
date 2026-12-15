package mz.nodi.planning;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static mz.nodi.planning.PlanningModels.*;

@Service
class Pricing {
    record Fare(int id, String category, String name, int base, int km, int minute, int minimum,
                BigDecimal multiplier, String snapshot) {
        long total(int meters, int seconds) {
            // A common denominator of 3000 keeps metres and seconds exact until the last cent.
            long scaled = 3000L * base + 3L * km * meters + 50L * minute * seconds;
            long amount = BigDecimal.valueOf(scaled).multiply(multiplier)
                .divide(BigDecimal.valueOf(3000), 0, RoundingMode.HALF_UP).longValueExact();
            return Math.max(minimum, amount);
        }
    }

    private final JdbcClient db;
    Pricing(JdbcClient db) { this.db = db; }

    @Transactional
    public Estimate estimate(UUID user, Journey trip, Route route) {
        Instant now = Instant.now();
        int hour = now.atZone(ZoneId.of("Africa/Maputo")).getHour();
        Instant expires = now.plusSeconds(300).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        int discount = trip.coupon()==null ? 0 : db.sql("""
            SELECT percent FROM promotions WHERE code=? AND enabled
            AND until_date >= (now() AT TIME ZONE 'Africa/Maputo')::date
            """).param(trip.coupon()).query(Integer.class).optional()
            .orElseThrow(()->new ResponseStatusException(HttpStatus.CONFLICT));
        var fares = db.sql("""
            SELECT DISTINCT ON (category) f.*, c.name, to_jsonb(f)::text AS snapshot
            FROM fares f JOIN categories c ON c.code=f.category JOIN zones z ON z.id=f.zone_id
            WHERE c.enabled AND ? >= start_hour AND ? < end_hour
              AND ST_Covers(z.boundary, ST_SetSRID(ST_MakePoint(?,?),4326))
            ORDER BY category, priority DESC, (end_hour-start_hour), f.id DESC
            """).params(hour,hour,trip.origin().lon(),trip.origin().lat())
            .query((r,i) -> new Fare(r.getInt("id"),r.getString("category"),r.getString("name"),
                r.getInt("base_cents"),r.getInt("km_cents"),r.getInt("minute_cents"),
                r.getInt("minimum_cents"),r.getBigDecimal("multiplier"),r.getString("snapshot"))).list();
        if (fares.isEmpty()) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY);
        List<Quote> quotes = new ArrayList<>();
        for (var fare : fares) {
            var quote = new Quote(UUID.randomUUID(),fare.category(),fare.name(),BigDecimal.valueOf(fare.total(route.meters(),route.seconds())).multiply(BigDecimal.valueOf(100-discount,2)).setScale(0,RoundingMode.HALF_UP).longValueExact());
            db.sql("""
                INSERT INTO quotes(id,user_id,fare_id,fare_snapshot,origin,destination,distance_m,duration_s,total_cents,expires_at)
                VALUES (?,?,?,?::jsonb || jsonb_build_object('coupon',?::text,'discount',?::int),ST_SetSRID(ST_MakePoint(?,?),4326),ST_SetSRID(ST_MakePoint(?,?),4326),?,?,?,?)
                """).params(quote.id(),user,fare.id(),fare.snapshot(),trip.coupon()==null?"":trip.coupon(),discount,trip.origin().lon(),trip.origin().lat(),
                    trip.destination().lon(),trip.destination().lat(),route.meters(),route.seconds(),
                    quote.totalCents(),expires.atOffset(ZoneOffset.UTC)).update();
            quotes.add(quote);
        }
        quotes.sort(Comparator.comparingLong(Quote::totalCents));
        return new Estimate(route,"MZN",expires,quotes);
    }
}
