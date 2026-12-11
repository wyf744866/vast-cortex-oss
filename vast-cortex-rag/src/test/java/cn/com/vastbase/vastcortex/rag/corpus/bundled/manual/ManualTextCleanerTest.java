package cn.com.vastbase.vastcortex.rag.corpus.bundled.manual;

import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ManualTextCleanerTest {

    private ManualTextCleaner newCleaner() {
        return new ManualTextCleaner(new RagProperties());
    }

    @Test
    void cleanPageStripsPageNumbers() {
        ManualTextCleaner cleaner = newCleaner();
        String page = "正文第一行\n42\nxii\n正文最后一行";
        assertEquals("正文第一行\n正文最后一行", cleaner.cleanPage(page));
    }

    @Test
    void cleanPageStripsTocLeaderLines() {
        ManualTextCleaner cleaner = newCleaner();
        // spaced-dot 点引线 + 行尾页码 → TOC 条目，删整行。
        String page = "第3章 配置 . . . . 45\n正文段落";
        assertEquals("正文段落", cleaner.cleanPage(page));
    }

    @Test
    void cleanPageKeepsEllipsisInBody() {
        ManualTextCleaner cleaner = newCleaner();
        // 正文省略号无行尾数字，不是 TOC 引线行，保留。
        String page = "以此类推...继续说明";
        assertEquals("以此类推...继续说明", cleaner.cleanPage(page));
    }

    @Test
    void cleanPageCollapsesBlankLines() {
        ManualTextCleaner cleaner = newCleaner();
        String page = "\n\nA\n\n\nB\n\n";
        assertEquals("A\n\nB", cleaner.cleanPage(page));
    }

    @Test
    void isTocPageDetectsSpacedDotLeaders() {
        ManualTextCleaner cleaner = newCleaner();
        String tocPage = "第一章 概述 . . . . 1\n第二章 安装 . . . . 12\n第三章 配置 . . . . 45";
        assertTrue(cleaner.isTocPage(tocPage));
    }

    @Test
    void isTocPageRejectsBodyText() {
        ManualTextCleaner cleaner = newCleaner();
        String body = "本章描述系统配置。配置项见下表。\n参数 A 控制超时。\n参数 B 控制重试。";
        assertFalse(cleaner.isTocPage(body));
    }

    @Test
    void headerFooterVoteIncludesRepeatedLines() {
        ManualTextCleaner cleaner = newCleaner();
        List<String> pages = List.of(
                "手册标题\n正文一\n页脚",
                "手册标题\n正文二\n页脚",
                "手册标题\n正文三\n页脚",
                "手册标题\n正文四\n页脚");
        Set<String> template = cleaner.buildHeaderFooterTemplate(pages);
        assertTrue(template.contains("手册标题"));
        assertTrue(template.contains("页脚"));
    }

    @Test
    void headerFooterVoteSparesUniqueTitle() {
        ManualTextCleaner cleaner = newCleaner();
        // 唯一标题"第四章 异常"只出现一次，宁少删不入模板；重复页眉/页脚入模板。
        List<String> pages = List.of(
                "第四章 异常\n正文一\n页脚",
                "手册标题\n正文二\n页脚",
                "手册标题\n正文三\n页脚",
                "手册标题\n正文四\n页脚");
        Set<String> template = cleaner.buildHeaderFooterTemplate(pages);
        assertFalse(template.contains("第四章 异常"));
        assertTrue(template.contains("手册标题"));
        assertTrue(template.contains("页脚"));
    }

    @Test
    void stripHeaderFooterRemovesTemplateOnly() {
        ManualTextCleaner cleaner = newCleaner();
        Set<String> template = Set.of("手册标题", "页脚");
        String page = "手册标题\n正文内容\n页脚";
        assertEquals("正文内容", cleaner.stripHeaderFooter(page, template));
    }

    @Test
    void streamingHeaderFooterVoteMatchesBatch() {
        ManualTextCleaner cleaner = newCleaner();
        List<String> pages = List.of(
                "手册标题\n正文一\n页脚",
                "手册标题\n正文二\n页脚",
                "手册标题\n正文三\n页脚",
                "手册标题\n正文四\n页脚");
        Map<String, Integer> counts = new HashMap<>();
        for (String page : pages) {
            cleaner.acceptHeaderFooterVote(page, counts);
        }
        assertEquals(cleaner.buildHeaderFooterTemplate(pages),
                cleaner.finishHeaderFooterTemplate(counts, pages.size()));
    }
}
