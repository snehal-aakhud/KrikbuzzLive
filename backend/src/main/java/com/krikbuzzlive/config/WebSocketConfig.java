package com.krikbuzzlive.config;

import com.krikbuzzlive.websocket.MatchHandshakeInterceptor;
import com.krikbuzzlive.websocket.MatchWebSocketHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final MatchWebSocketHandler matchWebSocketHandler;
    private final MatchHandshakeInterceptor matchHandshakeInterceptor;
    private final AppProperties appProperties;

    public WebSocketConfig(
        MatchWebSocketHandler matchWebSocketHandler,
        MatchHandshakeInterceptor matchHandshakeInterceptor,
        AppProperties appProperties
    ) {
        this.matchWebSocketHandler = matchWebSocketHandler;
        this.matchHandshakeInterceptor = matchHandshakeInterceptor;
        this.appProperties = appProperties;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(matchWebSocketHandler, "/ws")
            .addInterceptors(matchHandshakeInterceptor)
            .setAllowedOriginPatterns("*");
    }
}
