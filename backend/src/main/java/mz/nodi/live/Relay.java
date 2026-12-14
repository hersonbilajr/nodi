package mz.nodi.live;

import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;

@Configuration
@ConditionalOnProperty(name="nodi.relay",matchIfMissing=true)
class Relay {
    private static final String CHANNEL="nodi:live";
    private final JdbcClient db;
    private final StringRedisTemplate redis;

    Relay(JdbcClient db,StringRedisTemplate redis) {this.db=db; this.redis=redis;}

    @Bean RedisMessageListenerContainer listener(RedisConnectionFactory connection,SimpMessagingTemplate broker) {
        var container=new RedisMessageListenerContainer();
        container.setConnectionFactory(connection);
        container.addMessageListener((message,pattern)->{
            var fields=new String(message.getBody(),StandardCharsets.UTF_8).split(":");
            broker.convertAndSendToUser(fields[0],"/queue/events",Map.of("tripId",fields[1],"type",fields[2]));
        },new ChannelTopic(CHANNEL));
        return container;
    }

    // Publishing twice after a rollback is harmless. The cursor identifies durable events.
    @Scheduled(fixedDelay=250)
    @Transactional
    public void publish() {
        var rows=db.sql("""
            DELETE FROM live_outbox WHERE id IN
              (SELECT id FROM live_outbox ORDER BY id LIMIT 100 FOR UPDATE SKIP LOCKED)
            RETURNING recipient || ':' || trip_id || ':' || kind
            """).query(String.class).list();
        for (var row:rows) redis.convertAndSend(CHANNEL,row);
    }
}
