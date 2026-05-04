package interview.guide.modules.knowledgebase.support;

import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从面试/招聘类文本中提取核心关键词，生成可比较的去重签名（排序后拼接）。
 */
public final class KnowledgeBaseKeywordUtils {

    private static final Pattern CHINESE = Pattern.compile("[\u4e00-\u9fa5]{2,}");
    private static final Pattern ENGLISH = Pattern.compile("[A-Za-z][A-Za-z0-9+#.]{1,63}");
    private static final Pattern YEAR = Pattern.compile("\\b(19|20)\\d{2}\\b");

    private KnowledgeBaseKeywordUtils() {}

    /**
     * 生成关键词规范签名：完全相同的签名视为「关键词完全重合」候选。
     */
    public static String canonicalKeywordSignature(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        Set<String> keys = new TreeSet<>();
        collect(CHINESE, text, keys, false);
        collect(ENGLISH, text, keys, true);
        collect(YEAR, text, keys, false);
        if (keys.isEmpty()) {
            return "";
        }
        return String.join("|", keys);
    }

    private static void collect(Pattern p, String text, Set<String> keys, boolean lowerAscii) {
        Matcher m = p.matcher(text);
        while (m.find()) {
            String g = m.group().trim();
            if (g.length() < 2) {
                continue;
            }
            keys.add(lowerAscii ? g.toLowerCase(Locale.ROOT) : g);
        }
    }
}
