package mz.nodi.matching;

import java.time.*;
import java.util.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Component
class Proximity {
    record Position(UUID id, double lon, double lat) {}
    private final StringRedisTemplate redis;
    Proximity(StringRedisTemplate redis) { this.redis = redis; }

    private List<String> keys(String category) {
        String prefix = "nodi:{" + category + "}:";
        return List.of(prefix+"geo",prefix+"seen");
    }

    // Keep the timestamp and position atomic, even with multiple API replicas.
    private static final DefaultRedisScript<Long> WRITE = new DefaultRedisScript<>("""
        local previous = redis.call('ZSCORE',KEYS[2],ARGV[1])
        if previous and tonumber(previous) > tonumber(ARGV[4]) then return 0 end
        redis.call('GEOADD',KEYS[1],ARGV[2],ARGV[3],ARGV[1])
        redis.call('ZADD',KEYS[2],ARGV[4],ARGV[1])
        return 1
        """, Long.class);
    private static final DefaultRedisScript<Long> REMOVE = new DefaultRedisScript<>("""
        redis.call('ZREM',KEYS[1],ARGV[1])
        return redis.call('ZREM',KEYS[2],ARGV[1])
        """, Long.class);
    private static final DefaultRedisScript<List> FIND = new DefaultRedisScript<>("""
        local stale = redis.call('ZRANGEBYSCORE',KEYS[2],'-inf',ARGV[1],'LIMIT',0,500)
        for _,id in ipairs(stale) do
          redis.call('ZREM',KEYS[1],id)
          redis.call('ZREM',KEYS[2],id)
        end
        local hits = redis.call('GEOSEARCH',KEYS[1],'FROMLONLAT',ARGV[2],ARGV[3],
                                'BYRADIUS',ARGV[4],'km','ASC','WITHCOORD')
        local result = {}
        for _,hit in ipairs(hits) do
          local seen = redis.call('ZSCORE',KEYS[2],hit[1])
          if seen and tonumber(seen) > tonumber(ARGV[1]) then
            table.insert(result,hit[1]..','..hit[2][1]..','..hit[2][2])
          end
        end
        return result
        """, List.class);

    void update(String category, Position p, Instant observed) {
        redis.execute(WRITE,keys(category),p.id().toString(),Double.toString(p.lon()),
            Double.toString(p.lat()),Long.toString(Math.min(observed.toEpochMilli(),System.currentTimeMillis())));
    }
    void remove(String category, UUID id) {
        redis.execute(REMOVE,keys(category),id.toString());
    }
    boolean fresh(String category, UUID id) {
        Double stamp = redis.opsForZSet().score(keys(category).get(1),id.toString());
        return stamp != null && stamp > System.currentTimeMillis()-20000;
    }
    List<Position> nearby(String category,double lon,double lat,double radius) {
        var hits = redis.execute(FIND,keys(category),Long.toString(System.currentTimeMillis()-20000),
            Double.toString(lon),Double.toString(lat),Double.toString(radius));
        List<Position> points = new ArrayList<>();
        for (Object hit : hits) {
            var parts = hit.toString().split(",");
            points.add(new Position(UUID.fromString(parts[0]),Double.parseDouble(parts[1]),Double.parseDouble(parts[2])));
        }
        return points;
    }
}
