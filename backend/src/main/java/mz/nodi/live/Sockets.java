package mz.nodi.live;

import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.*;
import org.springframework.messaging.simp.config.*;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.support.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.socket.config.annotation.*;

@Configuration
@EnableWebSocketMessageBroker
class Sockets implements WebSocketMessageBrokerConfigurer {
    private final ConcurrentHashMap<WebSocketSession,Instant> expiry=new ConcurrentHashMap<>();

    @Override public void configureWebSocketTransport(WebSocketTransportRegistration transport) {
        transport.addDecoratorFactory(handler->new WebSocketHandlerDecorator(handler) {
            @Override public void afterConnectionEstablished(WebSocketSession session) throws Exception {
                if (!(session.getPrincipal() instanceof JwtAuthenticationToken jwt)) {
                    session.close(CloseStatus.POLICY_VIOLATION);
                    return;
                }
                expiry.put(session,jwt.getToken().getExpiresAt());
                super.afterConnectionEstablished(session);
            }
            @Override public void afterConnectionClosed(WebSocketSession session,CloseStatus status) throws Exception {
                expiry.remove(session);
                super.afterConnectionClosed(session,status);
            }
        });
    }
    @Scheduled(fixedDelay=1000)
    void expireSessions() {
        expiry.forEach((session,until)->{
            if (!until.isAfter(Instant.now())) {
                try { session.close(CloseStatus.POLICY_VIOLATION); }
                catch(java.io.IOException ignored) { if (!session.isOpen()) expiry.remove(session); }
            }
        });
    }

    @Override public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws");
    }
    @Override public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/queue");
        registry.setUserDestinationPrefix("/user");
    }
    @Override public void configureClientInboundChannel(ChannelRegistration channel) {
        channel.interceptors(new ChannelInterceptor() {
            @Override public Message<?> preSend(Message<?> message,MessageChannel channel) {
                var h=MessageHeaderAccessor.getAccessor(message,StompHeaderAccessor.class);
                if (h==null || h.getCommand()==null || h.getCommand()==StompCommand.DISCONNECT) return message;
                if (!(h.getUser() instanceof JwtAuthenticationToken jwt)
                    || !jwt.getToken().getExpiresAt().isAfter(Instant.now())) throw new MessagingException("Expired");
                return switch(h.getCommand()) {
                    case CONNECT, STOMP, UNSUBSCRIBE -> message;
                    case SUBSCRIBE -> {
                        if (!"/user/queue/events".equals(h.getDestination())) throw new MessagingException("Forbidden");
                        yield message;
                    }
                    default -> throw new MessagingException("Read only");
                };
            }
        });
    }
}
