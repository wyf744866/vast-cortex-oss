package cn.com.vastbase.vastcortex.rag.api;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RetrievalHitTest {

    @Test
    void emptyListIsMiss() {
        RetrievalHit hit = RetrievalHit.ofBlocks(List.of(), 8);
        assertFalse(hit.isHit());
        assertEquals(0, hit.hitCount());
        assertEquals("", hit.content());
    }

    @Test
    void allBlankBlocksIsMiss() {
        RetrievalHit hit = RetrievalHit.ofBlocks(Arrays.asList("  ", "", null), 8);
        assertFalse(hit.isHit());
        assertEquals("", hit.content());
    }

    @Test
    void underMaxJoinsWithSeparator() {
        RetrievalHit hit = RetrievalHit.ofBlocks(List.of("a", "b"), 8);
        assertEquals(2, hit.hitCount());
        assertEquals("a\n\n---\n\nb", hit.content());
    }

    @Test
    void blocksRoundTripsOfBlocks() {
        RetrievalHit hit = RetrievalHit.ofBlocks(List.of("a", "b"), 8);
        assertEquals(List.of("a", "b"), hit.blocks());
        assertEquals(List.of(), RetrievalHit.miss().blocks());
    }

    @Test
    void overMaxTruncatesAndHitCountMatchesJoined() {
        RetrievalHit hit = RetrievalHit.ofBlocks(
                List.of("1", "2", "3", "4", "5", "6", "7", "8", "9", "10"),
                RetrievalHit.DEFAULT_CONTENT_JOIN_MAX);
        assertEquals(RetrievalHit.DEFAULT_CONTENT_JOIN_MAX, hit.hitCount());
        assertTrue(hit.content().startsWith("1\n\n---\n\n2"));
        assertFalse(hit.content().contains("9"));
        assertFalse(hit.content().contains("10"));
    }

    @Test
    void nonPositiveMaxIsMiss() {
        assertFalse(RetrievalHit.ofBlocks(List.of("a"), 0).isHit());
        assertFalse(RetrievalHit.ofBlocks(List.of("a"), -1).isHit());
    }
}
