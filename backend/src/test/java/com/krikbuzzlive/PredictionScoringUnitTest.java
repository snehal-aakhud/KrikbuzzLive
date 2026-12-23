package com.krikbuzzlive;

import com.krikbuzzlive.service.PredictionService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PredictionScoringUnitTest {

    @Test
    void bucketMappingMatchesSpec() {
        assertEquals("0-5", PredictionService.bucketForRuns(0));
        assertEquals("0-5", PredictionService.bucketForRuns(5));
        assertEquals("6-10", PredictionService.bucketForRuns(6));
        assertEquals("6-10", PredictionService.bucketForRuns(10));
        assertEquals("11+", PredictionService.bucketForRuns(11));
        assertEquals("11+", PredictionService.bucketForRuns(24));
    }

    @Test
    void pointsAwardExactAdjacentAndMiss() {
        assertEquals(10, PredictionService.calculatePoints("0-5", "0-5"));
        assertEquals(10, PredictionService.calculatePoints("6-10", "6-10"));
        assertEquals(10, PredictionService.calculatePoints("11+", "11+"));

        assertEquals(3, PredictionService.calculatePoints("0-5", "6-10"));
        assertEquals(3, PredictionService.calculatePoints("6-10", "0-5"));
        assertEquals(3, PredictionService.calculatePoints("6-10", "11+"));
        assertEquals(3, PredictionService.calculatePoints("11+", "6-10"));

        assertEquals(0, PredictionService.calculatePoints("0-5", "11+"));
        assertEquals(0, PredictionService.calculatePoints("11+", "0-5"));
    }
}
