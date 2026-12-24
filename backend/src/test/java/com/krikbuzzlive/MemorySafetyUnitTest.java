package com.krikbuzzlive;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzzlive.config.AppProperties;
import com.krikbuzzlive.entity.Delivery;
import com.krikbuzzlive.entity.Match;
import com.krikbuzzlive.repository.DeliveryRepository;
import com.krikbuzzlive.repository.MatchPlayerRepository;
import com.krikbuzzlive.repository.MatchRepository;
import com.krikbuzzlive.service.ChatRateLimiter;
import com.krikbuzzlive.service.MatchService;
import com.krikbuzzlive.service.MatchStatsService;
import com.krikbuzzlive.service.MatchWebSocketBroadcaster;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MemorySafetyUnitTest {

    @Test
    void chatRateLimiterPrunesExpiredEntries() {
        AppProperties props = new AppProperties();
        props.getChat().setMaxMessagesPerWindow(5);
        props.getChat().setWindowSeconds(1);

        ChatRateLimiter limiter = new ChatRateLimiter(props);
        for (long userId = 1; userId <= 100; userId++) {
            limiter.checkAndRecord(userId);
        }
        assertEquals(100, limiter.getTrackedUserCount());

        // Advance past the 1s window explicitly
        limiter.pruneExpiredUsers(System.currentTimeMillis() + 2000L);
        assertEquals(0, limiter.getTrackedUserCount(), "Expired rate-limit entries must be evicted");
    }

    @Test
    void matchServiceBoundsBallsSinceAndReturnsAscendingOrder() {
        MatchRepository matchRepo = mock(MatchRepository.class);
        MatchPlayerRepository playerRepo = mock(MatchPlayerRepository.class);
        DeliveryRepository deliveryRepo = mock(DeliveryRepository.class);
        MatchStatsService statsService = mock(MatchStatsService.class);

        Match match = new Match();
        match.setId("demo");
        match.setTitle("Test");
        match.setVenue("Venue");
        match.setFormat("T20");
        match.setOversLimit(20);
        match.setTeamAName("A");
        match.setTeamAShort("AAA");
        match.setTeamAColor("#000");
        match.setTeamBName("B");
        match.setTeamBShort("BBB");
        match.setTeamBColor("#fff");
        match.setBattingTeam("AAA");
        match.setBowlingTeam("BBB");
        match.setLastSeq(250);
        match.setUpdatedAt(Instant.now());

        when(matchRepo.findById("demo")).thenReturn(Optional.of(match));

        // Simulate DESC page of latest 3 deliveries: seq 250, 249, 248
        List<Delivery> desc = List.of(delivery(250), delivery(249), delivery(248));
        when(deliveryRepo.findByMatchIdAndSeqGreaterThanOrderBySeqDesc(eq("demo"), eq(0), any(Pageable.class)))
            .thenReturn(desc);

        MatchService service = new MatchService(matchRepo, playerRepo, deliveryRepo, statsService);
        var resp = service.getBallsSince("demo", 0);

        assertEquals(3, resp.balls().size());
        assertEquals(248, resp.balls().get(0).seq());
        assertEquals(249, resp.balls().get(1).seq());
        assertEquals(250, resp.balls().get(2).seq());
        verify(deliveryRepo).findByMatchIdAndSeqGreaterThanOrderBySeqDesc(
            eq("demo"), eq(0), argThat(p -> p.getPageSize() == 200));
        verify(deliveryRepo, never()).findByMatchIdAndSeqGreaterThanOrderBySeqAsc(anyString(), anyInt());
    }

    @Test
    void broadcasterReplaysBoundedLatestBallsInAscendingOrderAndUnregistersCleanly() throws Exception {
        DeliveryRepository deliveryRepo = mock(DeliveryRepository.class);
        Executor directExecutor = Runnable::run;
        MatchWebSocketBroadcaster broadcaster = new MatchWebSocketBroadcaster(
            new ObjectMapper().findAndRegisterModules(), deliveryRepo, directExecutor
        );

        List<Delivery> desc = new ArrayList<>(List.of(delivery(503), delivery(502), delivery(501)));
        when(deliveryRepo.findByMatchIdAndSeqGreaterThanOrderBySeqDesc(eq("demo"), eq(0), any(Pageable.class)))
            .thenReturn(desc);

        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn("s-1");
        when(session.isOpen()).thenReturn(true);

        List<String> sent = Collections.synchronizedList(new ArrayList<>());
        doAnswer(inv -> {
            sent.add(((TextMessage) inv.getArgument(0)).getPayload());
            return null;
        }).when(session).sendMessage(any(TextMessage.class));

        broadcaster.registerAndReplay(session, "demo", 0);

        assertEquals(3, sent.size());
        assertTrue(sent.get(0).contains("\"seq\":501"));
        assertTrue(sent.get(1).contains("\"seq\":502"));
        assertTrue(sent.get(2).contains("\"seq\":503"));
        assertEquals(1, broadcaster.getConnectedClientCount());

        broadcaster.unregister(session);
        assertEquals(0, broadcaster.getConnectedClientCount());
    }

    private Delivery delivery(int seq) {
        Delivery d = new Delivery();
        d.setMatchId("demo");
        d.setSeq(seq);
        d.setCycle(1);
        d.setInnings(1);
        d.setOverNumber(1);
        d.setBallInOver(1);
        d.setOverLabel("0.1");
        d.setBattingTeam("AAA");
        d.setBowlingTeam("BBB");
        d.setBatterId(1L);
        d.setBatterName("Batter");
        d.setBowlerId(2L);
        d.setBowlerName("Bowler");
        d.setEventLabel("1");
        d.setScoreOvers("0.1");
        d.setCommentarySource("PENDING");
        d.setCreatedAt(Instant.now());
        return d;
    }
}
