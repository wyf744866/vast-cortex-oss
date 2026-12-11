package cn.com.vastbase.vastcortex.rag.corpus.bundled.rule;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 规则源语法规范化：折叠空白/大小写，精度参数折叠为 p,s / n，便于精确命中。
 */
public final class RuleSyntaxNormalizer {

    private static final Pattern PRECISION_PS = Pattern.compile(
            "\\(\\s*\\d+\\s*,\\s*\\d+\\s*\\)");
    private static final Pattern LENGTH_N = Pattern.compile("\\(\\s*\\d+\\s*\\)");
    private static final Pattern MULTI_SPACE = Pattern.compile("\\s+");

    private RuleSyntaxNormalizer() {
    }

    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty()) {
            return "";
        }
        s = MULTI_SPACE.matcher(s).replaceAll(" ");
        Matcher ps = PRECISION_PS.matcher(s);
        s = ps.replaceAll("(p,s)");
        Matcher n = LENGTH_N.matcher(s);
        s = n.replaceAll("(n)");
        s = s.replace(" (", "(");
        return s;
    }
}
