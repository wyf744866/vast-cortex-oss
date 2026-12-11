package cn.com.vastbase.vastcortex.rag.corpus.bundled.rule;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RuleSyntaxNormalizerTest {

    @Test
    void foldsPrecisionAndLength() {
        assertEquals("number(p,s)", RuleSyntaxNormalizer.normalize("NUMBER(10,2)"));
        assertEquals("number(p,s)", RuleSyntaxNormalizer.normalize("number ( 10 , 2 )"));
        assertEquals("varchar2(n)", RuleSyntaxNormalizer.normalize("VARCHAR2(100)"));
        assertEquals("char(n)", RuleSyntaxNormalizer.normalize("  CHAR(10)  "));
    }

    @Test
    void blankToEmpty() {
        assertEquals("", RuleSyntaxNormalizer.normalize(null));
        assertEquals("", RuleSyntaxNormalizer.normalize("   "));
    }
}
