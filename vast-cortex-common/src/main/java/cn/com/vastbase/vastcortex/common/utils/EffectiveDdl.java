package cn.com.vastbase.vastcortex.common.utils;

import cn.com.vastbase.vastcortex.common.model.ExecutableDdlKeyword;

import java.util.Locale;
import java.util.Optional;

/**
 * 从模型输出里找「可执行 SQL」段。
 * <ul>
 *   <li>{@link #hasExecutableSql} — convert：有没有 schema 落地 DDL（{@link ExecutableDdlKeyword}）</li>
 *   <li>{@link #extractExecutableSql} — verify：从脚本起点截到文末（额外认 {@code BEGIN} 事务壳）</li>
 * </ul>
 * 扫描：跳过注释/围栏噪声 → 看语句首词 → 未命中则前进到「下一行」与「下一个 {@code ;}」中较近处再试。
 * 噪声内的分号不参与切分，避免注释切断真 DDL。
 */
public final class EffectiveDdl {

    private static final String BEGIN = "BEGIN";

    /** 语句首词匹配策略：两套 API 语义不同，勿混用。 */
    private enum StartMatch {
        /** 仅 schema DDL 关键字（convert 防假成功） */
        SCHEMA_DDL,
        /** schema DDL + BEGIN（verify 抽取可含事务壳） */
        SCRIPT_INCLUDING_BEGIN
    }

    private EffectiveDdl() {
    }

    /**
     * convert：是否存在以 {@link ExecutableDdlKeyword} 开头的语句。
     * 纯 {@code BEGIN}/{@code ROLLBACK} 事务壳不算落地。
     */
    public static boolean hasExecutableSql(String sql) {
        return indexOfAcceptedStart(sql, StartMatch.SCHEMA_DDL) >= 0;
    }

    /**
     * verify：从首条可接受语句截到文末（可含 {@code BEGIN} 起笔）。
     * 是否「有真 DDL」仍看 {@link #hasExecutableSql}。
     */
    public static Optional<String> extractExecutableSql(String sql) {
        if (sql == null || sql.isBlank()) {
            return Optional.empty();
        }
        int start = indexOfAcceptedStart(sql, StartMatch.SCRIPT_INCLUDING_BEGIN);
        if (start < 0) {
            return Optional.empty();
        }
        String body = stripTrailingMarkdownFence(sql.substring(start).trim());
        if (body.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(body);
    }

    /**
     * @return 命中语句起点下标；未找到为 -1
     */
    private static int indexOfAcceptedStart(String sql, StartMatch match) {
        if (sql == null || sql.isBlank()) {
            return -1;
        }
        int pos = 0;
        int n = sql.length();
        while (pos < n) {
            int head = skipNoise(sql, pos);
            if (head >= n) {
                return -1;
            }
            if (acceptsFirstWord(firstWord(sql, head), match)) {
                return head;
            }
            int next = advancePastRejected(sql, head);
            if (next <= pos) {
                return -1;
            }
            pos = next;
        }
        return -1;
    }

    private static boolean acceptsFirstWord(String word, StartMatch match) {
        if (ExecutableDdlKeyword.matches(word)) {
            return true;
        }
        if (match == StartMatch.SCRIPT_INCLUDING_BEGIN) {
            return isBegin(word);
        }
        return false;
    }

    private static boolean isBegin(String word) {
        if (word == null || word.isEmpty()) {
            return false;
        }
        return BEGIN.equals(word.toUpperCase(Locale.ROOT));
    }

    /** 未命中时前进：下一行起点 与 下一 ASCII 分号后，取较近且能推进者。 */
    private static int advancePastRejected(String sql, int head) {
        int nextLine = skipToNextLine(sql, head);
        int semi = sql.indexOf(';', head);
        if (semi < 0) {
            return nextLine;
        }
        int afterSemi = semi + 1;
        if (afterSemi < nextLine) {
            return afterSemi;
        }
        return nextLine;
    }

    /** 去掉文末单独一行的 markdown 围栏 {@code ```}。 */
    private static String stripTrailingMarkdownFence(String body) {
        String trimmed = body.trim();
        int lastNl = trimmed.lastIndexOf('\n');
        String lastLine = lastNl < 0 ? trimmed : trimmed.substring(lastNl + 1);
        if (!lastLine.trim().equals("```")) {
            return trimmed;
        }
        if (lastNl < 0) {
            return "";
        }
        return trimmed.substring(0, lastNl).trim();
    }

    /**
     * 跳过空白、行注释（-- / #）、markdown 围栏行、成对块注释。
     * 未闭合块注释只丢掉本行，避免吞掉后续 DDL。
     */
    private static int skipNoise(String sql, int from) {
        int i = from;
        int n = sql.length();
        while (i < n) {
            i = skipWhitespace(sql, i);
            if (i >= n) {
                return n;
            }
            if (sql.startsWith("--", i) || sql.startsWith("#", i)) {
                i = skipToNextLine(sql, i);
                continue;
            }
            if (sql.startsWith("```", i)) {
                i = skipToNextLine(sql, i);
                continue;
            }
            if (sql.startsWith("/*", i)) {
                int end = sql.indexOf("*/", i + 2);
                if (end >= 0) {
                    i = end + 2;
                    continue;
                }
                i = skipToNextLine(sql, i);
                continue;
            }
            return i;
        }
        return n;
    }

    private static int skipWhitespace(String sql, int from) {
        int i = from;
        while (i < sql.length() && Character.isWhitespace(sql.charAt(i))) {
            i++;
        }
        return i;
    }

    private static int skipToNextLine(String sql, int from) {
        int i = from;
        int n = sql.length();
        while (i < n) {
            char c = sql.charAt(i);
            i++;
            if (c == '\n') {
                return i;
            }
            if (c == '\r') {
                if (i < n && sql.charAt(i) == '\n') {
                    i++;
                }
                return i;
            }
        }
        return n;
    }

    private static String firstWord(String sql, int from) {
        int i = from;
        int n = sql.length();
        while (i < n) {
            char c = sql.charAt(i);
            if (Character.isWhitespace(c) || c == '(' || c == ';') {
                break;
            }
            i++;
        }
        return sql.substring(from, i);
    }
}
