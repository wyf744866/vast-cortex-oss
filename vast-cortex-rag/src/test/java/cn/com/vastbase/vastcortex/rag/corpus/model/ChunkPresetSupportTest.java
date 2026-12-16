package cn.com.vastbase.vastcortex.rag.corpus.model;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChunkPresetSupportTest {

    @Test
    void missingPresetResolvesToGeneral() {
        assertEquals(ChunkPresetId.GENERAL, ChunkPresetSupport.resolveOrGeneral(null));
        assertEquals(ChunkPresetId.GENERAL, ChunkPresetSupport.resolveOrGeneral(""));
        assertEquals(ChunkPresetId.GENERAL, ChunkPresetSupport.resolveOrGeneral("{}"));
        assertEquals("general", ChunkPresetSupport.detailWire(CorpusOrigin.MANAGED, null));
    }

    @Test
    void writeAndReadRoundTrip() {
        String json = ChunkPresetSupport.write("{\"tokenSize\":800}", ChunkPresetId.LAWS);
        assertEquals(ChunkPresetId.LAWS, ChunkPresetSupport.resolveOrGeneral(json));
        assertEquals("laws", ChunkPresetSupport.readRaw(json));
        assertTrue(json.contains("tokenSize"));
    }

    @Test
    void unknownPresetRejected() {
        VastCortexBadRequestException ex = assertThrows(
                VastCortexBadRequestException.class, () -> ChunkPresetSupport.requireValid("raptor"));
        assertTrue(ex.getMessage().contains("raptor"));
        assertThrows(VastCortexBadRequestException.class,
                () -> ChunkPresetSupport.resolveOrGeneral("{\"chunkPresetId\":\"raptor\"}"));
    }

    @Test
    void bundledDetailOmitsPreset() {
        String json = ChunkPresetSupport.write(null, ChunkPresetId.QA);
        assertNull(ChunkPresetSupport.detailWire(CorpusOrigin.BUNDLED, json));
    }

    @Test
    void presetOnlyChangeDoesNotMarkStructure() {
        ChunkPolicy before = ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN);
        ChunkPolicy after = new ChunkPolicy(
                ChunkPolicyType.GENERIC_TOKEN, ChunkPresetSupport.write(null, ChunkPresetId.QA));
        assertFalse(ChunkPresetSupport.changesIndexStructure(before, after));

        ChunkPolicy typed = new ChunkPolicy(ChunkPolicyType.RULE_HEADING, null);
        assertTrue(ChunkPresetSupport.changesIndexStructure(before, typed));
    }

    @Test
    void catalogListsSixPresets() {
        assertEquals(6, ChunkPresetCatalog.list().size());
        assertEquals("semantic", ChunkPresetCatalog.list().get(5).id());
        assertFalse(ChunkPresetCatalog.list().get(0).description().isBlank());
    }
}
