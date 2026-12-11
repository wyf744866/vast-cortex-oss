package cn.com.vastbase.vastcortex.rag.vector.store;

import cn.com.vastbase.vastcortex.common.exception.VastCortexRagException;
import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VastbaseMetadataFilterConverterTest {

    @Test
    void eqSourceDbProducesArrowPredicateWithBoundParam() {
        Filter.Expression filter = new FilterExpressionBuilder().eq("source_db", "oracle").build();
        VastbaseMetadataFilterConverter.ConvertedFilter converted =
                VastbaseMetadataFilterConverter.convert(filter);
        assertEquals("metadata->>'source_db' = ?", converted.sqlFragment());
        assertEquals(List.of("oracle"), converted.params());
        assertFalse(converted.sqlFragment().contains("@@"));
        assertFalse(converted.sqlFragment().contains("jsonpath"));
    }

    @Test
    void eqTargetVersionProducesArrowPredicate() {
        Filter.Expression filter = new FilterExpressionBuilder().eq("target_version", "3.0.9").build();
        VastbaseMetadataFilterConverter.ConvertedFilter converted =
                VastbaseMetadataFilterConverter.convert(filter);
        assertEquals("metadata->>'target_version' = ?", converted.sqlFragment());
        assertEquals(List.of("3.0.9"), converted.params());
    }

    @Test
    void andCombinesEqPredicates() {
        FilterExpressionBuilder b = new FilterExpressionBuilder();
        Filter.Expression filter = b.and(b.eq("source_db", "oracle"), b.eq("target_version", "3.0.9")).build();
        VastbaseMetadataFilterConverter.ConvertedFilter converted =
                VastbaseMetadataFilterConverter.convert(filter);
        assertEquals(
                "metadata->>'source_db' = ? AND metadata->>'target_version' = ?",
                converted.sqlFragment());
        assertEquals(List.of("oracle", "3.0.9"), converted.params());
        assertFalse(converted.sqlFragment().contains("@@"));
    }

    @Test
    void nullExpressionIsEmpty() {
        VastbaseMetadataFilterConverter.ConvertedFilter converted =
                VastbaseMetadataFilterConverter.convert(null);
        assertTrue(converted.isEmpty());
        assertTrue(converted.params().isEmpty());
    }

    @Test
    void unsupportedOperatorFailsFast() {
        Filter.Expression filter = new FilterExpressionBuilder().ne("source_db", "oracle").build();
        assertThrows(VastCortexRagException.class,
                () -> VastbaseMetadataFilterConverter.convert(filter));
    }
}
