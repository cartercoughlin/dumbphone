package com.carter.maps.net;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Cleans a search query the way the on-device recognizer writes it. It spells numbers out
 * ("four thousand five hundred eight oak drive"), and geocoders only match house numbers as digits.
 * Plain Java so it is unit-tested on the computer.
 */
public final class SpokenQuery {
    private SpokenQuery() {}

    private static final List<String> UNITS = Arrays.asList(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
        "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen");
    private static final List<String> TENS = Arrays.asList(
        "", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety");

    /** "navigate to forty five oh eight main street" -> "4508 main street". Only the leading house number is converted. */
    public static String normalize(String q) {
        // Whisper ends every transcript with punctuation ("Starbox."), which address matching chokes on.
        String s = q.trim().replaceAll("[.!?,]+$", "").replaceFirst("(?i)^(navigate|directions|take me|go|drive) to ", "");
        String[] w = s.split("\\s+");
        int end = 0;
        while (end < w.length && isNumberWord(w[end].toLowerCase(Locale.US), end > 0)) end++;
        while (end > 0 && w[end - 1].equalsIgnoreCase("and")) end--;
        if (end == 0) return s;
        String digits = houseNumber(Arrays.copyOfRange(w, 0, end));
        StringBuilder out = new StringBuilder(digits);
        for (int i = end; i < w.length; i++) out.append(' ').append(w[i]);
        return out.toString();
    }

    /** True when the query starts with a house number, e.g. "4508 oak drive". */
    public static boolean looksLikeAddress(String q) {
        return q.matches("^\\d{1,6}[a-zA-Z]? +[a-zA-Z].*");
    }

    private static boolean isNumberWord(String t, boolean inRun) {
        return UNITS.contains(t) || TENS.indexOf(t) >= 2 || t.equals("oh") && inRun
            || t.equals("hundred") || t.equals("thousand") || t.equals("and") && inRun;
    }

    // Two spoken styles: counted ("four thousand five hundred eight" = 4508) and read in pairs or digits
    // ("forty five oh eight", "four five oh eight" = 4508). "hundred"/"thousand" mark the counted style.
    private static String houseNumber(String[] words) {
        String joined = String.join(" ", words).toLowerCase(Locale.US);
        if (joined.contains("hundred") || joined.contains("thousand")) {
            long total = 0, cur = 0;
            for (String raw : words) {
                String t = raw.toLowerCase(Locale.US);
                if (t.equals("and")) continue;
                if (t.equals("thousand")) { total += Math.max(cur, 1) * 1000; cur = 0; }
                else if (t.equals("hundred")) cur = Math.max(cur, 1) * 100;
                else cur += value(t);
            }
            return String.valueOf(total + cur);
        }
        StringBuilder d = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            String t = words[i].toLowerCase(Locale.US);
            if (t.equals("and")) continue;
            int tens = TENS.indexOf(t);
            if (tens >= 2) {
                String next = i + 1 < words.length ? words[i + 1].toLowerCase(Locale.US) : "";
                int u = UNITS.indexOf(next);
                if (u >= 1 && u <= 9) { d.append(tens * 10 + u); i++; } else d.append(tens * 10);
            } else d.append(value(t));
        }
        return d.toString();
    }

    private static int value(String t) {
        if (t.equals("oh")) return 0;
        int u = UNITS.indexOf(t);
        return u >= 0 ? u : TENS.indexOf(t) * 10;
    }
}
