package com.kayde.quizrenderer.core.util;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Virtual-keyboard transliteration engines (port of lib/translit.ts):
 * greedy longest-match conversion of Latin input to Cyrillic / hiragana with
 * IME-style sokuon and ん handling for Japanese.
 */
public final class Translit {

    private static final Map<String, String> RU_MAP = new LinkedHashMap<>();
    private static final Map<String, String> JA_MAP = new LinkedHashMap<>();
    private static final int RU_MAX;
    private static final int JA_MAX;
    private static final Set<String> VOWELS = Set.of("a", "i", "u", "e", "o");

    static {
        // Multi-char digraphs must be matched before single letters.
        ru("shch", "щ");
        ru("sch", "щ");
        ru("zh", "ж");
        ru("kh", "х");
        ru("ts", "ц");
        ru("ch", "ч");
        ru("sh", "ш");
        ru("ya", "я");
        ru("yu", "ю");
        ru("yo", "ё");
        ru("ja", "я");
        ru("ju", "ю");
        ru("jo", "ё");
        ru("ye", "е");
        ru("a", "а"); ru("b", "б"); ru("v", "в"); ru("g", "г"); ru("d", "д");
        ru("e", "е"); ru("z", "з"); ru("i", "и"); ru("y", "ы"); ru("k", "к");
        ru("l", "л"); ru("m", "м"); ru("n", "н"); ru("o", "о"); ru("p", "п");
        ru("r", "р"); ru("s", "с"); ru("t", "т"); ru("u", "у"); ru("f", "ф");
        ru("h", "х"); ru("c", "ц"); ru("w", "в"); ru("x", "кс"); ru("j", "й");

        // Yōon / extended digraphs (3+ letters) — matched first.
        ja("shya", "しゃ"); ja("shch", "しち"); ja("tch", "っち");
        ja("sha", "しゃ"); ja("shu", "しゅ"); ja("sho", "しょ"); ja("she", "しぇ");
        ja("cha", "ちゃ"); ja("chu", "ちゅ"); ja("cho", "ちょ"); ja("che", "ちぇ");
        ja("kya", "きゃ"); ja("kyu", "きゅ"); ja("kyo", "きょ");
        ja("gya", "ぎゃ"); ja("gyu", "ぎゅ"); ja("gyo", "ぎょ");
        ja("nya", "にゃ"); ja("nyu", "にゅ"); ja("nyo", "にょ");
        ja("hya", "ひゃ"); ja("hyu", "ひゅ"); ja("hyo", "ひょ");
        ja("bya", "びゃ"); ja("byu", "びゅ"); ja("byo", "びょ");
        ja("pya", "ぴゃ"); ja("pyu", "ぴゅ"); ja("pyo", "ぴょ");
        ja("mya", "みゃ"); ja("myu", "みゅ"); ja("myo", "みょ");
        ja("rya", "りゃ"); ja("ryu", "りゅ"); ja("ryo", "りょ");
        ja("ja", "じゃ"); ja("ju", "じゅ"); ja("jo", "じょ");
        ja("ka", "か"); ja("ki", "き"); ja("ku", "く"); ja("ke", "け"); ja("ko", "こ");
        ja("sa", "さ"); ja("shi", "し"); ja("su", "す"); ja("se", "せ"); ja("so", "そ");
        ja("ta", "た"); ja("chi", "ち"); ja("tsu", "つ"); ja("te", "て"); ja("to", "と");
        ja("na", "な"); ja("ni", "に"); ja("nu", "ぬ"); ja("ne", "ね"); ja("no", "の");
        ja("ha", "は"); ja("hi", "ひ"); ja("fu", "ふ"); ja("he", "へ"); ja("ho", "ほ");
        ja("ma", "ま"); ja("mi", "み"); ja("mu", "む"); ja("me", "め"); ja("mo", "も");
        ja("ya", "や"); ja("yu", "ゆ"); ja("yo", "よ");
        ja("ra", "ら"); ja("ri", "り"); ja("ru", "る"); ja("re", "れ"); ja("ro", "ろ");
        ja("wa", "わ"); ja("wo", "を");
        ja("ga", "が"); ja("gi", "ぎ"); ja("gu", "ぐ"); ja("ge", "げ"); ja("go", "ご");
        ja("za", "ざ"); ja("ji", "じ"); ja("zu", "ず"); ja("ze", "ぜ"); ja("zo", "ぞ");
        ja("da", "だ"); ja("di", "ぢ"); ja("du", "づ"); ja("de", "で"); ja("do", "ど");
        ja("ba", "ば"); ja("bi", "び"); ja("bu", "ぶ"); ja("be", "べ"); ja("bo", "ぼ");
        ja("pa", "ぱ"); ja("pi", "ぴ"); ja("pu", "ぷ"); ja("pe", "ぺ"); ja("po", "ぽ");
        ja("n'", "ん");
        ja("a", "あ"); ja("i", "い"); ja("u", "う"); ja("e", "え"); ja("o", "お");
        // Standalone n: only reached when no longer syllable matched.
        ja("n", "ん");

        RU_MAX = RU_MAP.keySet().stream().mapToInt(String::length).max().orElse(1);
        JA_MAX = JA_MAP.keySet().stream().mapToInt(String::length).max().orElse(1);
    }

    private static void ru(String k, String v) { RU_MAP.put(k, v); }
    private static void ja(String k, String v) { JA_MAP.put(k, v); }

    private Translit() {}

    public static final List<String> RUSSIAN_PALETTE = List.of(
            "а", "б", "в", "г", "д", "е", "ё", "ж", "з", "и", "й",
            "к", "л", "м", "н", "о", "п", "р", "с", "т", "у", "ф",
            "х", "ц", "ч", "ш", "щ", "ъ", "ы", "ь", "э", "ю", "я");

    public static final List<String> JAPANESE_PALETTE = List.of(
            "あ", "い", "う", "え", "お",
            "か", "き", "く", "け", "こ",
            "さ", "し", "す", "せ", "そ",
            "た", "ち", "つ", "て", "と",
            "な", "に", "ぬ", "ね", "の",
            "は", "ひ", "ふ", "へ", "ほ",
            "ま", "み", "む", "め", "も",
            "や", "ゆ", "よ",
            "ら", "り", "る", "れ", "ろ",
            "わ", "を", "ん",
            "が", "ぎ", "ぐ", "げ", "ご",
            "ざ", "じ", "ず", "ぜ", "ぞ",
            "だ", "ぢ", "づ", "で", "ど",
            "ば", "び", "ぶ", "べ", "ぼ",
            "ぱ", "ぴ", "ぷ", "ぺ", "ぽ",
            "っ", "ゃ", "ゅ", "ょ", "ー");

    public static String toRussian(String input) {
        return greedy(input, RU_MAP, RU_MAX);
    }

    public static String toJapanese(String input) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < input.length()) {
            String cur = String.valueOf(Character.toLowerCase(input.charAt(i)));
            String next = i + 1 < input.length()
                    ? String.valueOf(Character.toLowerCase(input.charAt(i + 1))) : null;
            // Sokuon: doubled consonant ("kk", "tt", ...) → っ + rest.
            if (next != null && cur.equals(next) && !"n".equals(cur)
                    && !VOWELS.contains(cur) && cur.matches("[a-z]")) {
                out.append("っ");
                i++;
                continue;
            }
            if (input.charAt(i) == '-') {
                out.append("ー");
                i++;
                continue;
            }
            int matchedLen = tryMatch(input, i, JA_MAP, JA_MAX);
            if (matchedLen > 0) {
                out.append(JA_MAP.get(input.substring(i, i + matchedLen).toLowerCase()));
                i += matchedLen;
            } else {
                out.append(input.charAt(i));
                i++;
            }
        }
        return out.toString();
    }

    private static String greedy(String input, Map<String, String> map, int maxLen) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < input.length()) {
            int matchedLen = tryMatch(input, i, map, maxLen);
            if (matchedLen > 0) {
                out.append(map.get(input.substring(i, i + matchedLen).toLowerCase()));
                i += matchedLen;
            } else {
                out.append(input.charAt(i));
                i++;
            }
        }
        return out.toString();
    }

    private static int tryMatch(String input, int i, Map<String, String> map, int maxLen) {
        int max = Math.min(maxLen, input.length() - i);
        for (int len = max; len >= 1; len--) {
            String key = input.substring(i, i + len).toLowerCase();
            if (map.containsKey(key)) return len;
        }
        return 0;
    }
}
