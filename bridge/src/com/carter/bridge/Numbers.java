package com.carter.bridge;

/** Phone-number rules for the bridge. Plain Java (no Android) so it is unit-tested on the computer. */
final class Numbers {
    private Numbers() {}

    /** Digits only. Keeps nothing else, not even a leading +. */
    static String digits(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') b.append(c);
        }
        return b.toString();
    }

    /**
     * The 10-digit US/Canada number for a contact or typed entry, or null if it can't go through the bridge.
     * Accepts "(555) 123-4567", "+1 555 123 4567", "1-555-123-4567". Rejects short codes, international
     * numbers, and anything with an extension or pause already in it.
     */
    static String usTen(String raw) {
        if (raw == null) return null;
        String t = raw.trim();
        if (t.indexOf(',') >= 0 || t.indexOf(';') >= 0 || t.indexOf('#') >= 0 || t.indexOf('*') >= 0) return null;
        if (t.startsWith("+") && !t.startsWith("+1")) return null;
        String d = digits(t);
        if (d.length() == 11 && d.charAt(0) == '1') d = d.substring(1);
        if (d.length() != 10) return null;
        // NANP: area code and exchange can't start with 0 or 1.
        if (d.charAt(0) < '2' || d.charAt(3) < '2') return null;
        return d;
    }

    /** Numbers to dial straight from the phone app (emergency, short codes), never through the bridge. */
    static boolean mustDialDirect(String raw) {
        String d = digits(raw);
        if (d.isEmpty()) return true;
        // 911, 988, 211, 311, 411, 511, 611, 711, 811 and other short codes, plus 112/999/000 from travel habits.
        if (d.length() <= 3) return true;
        switch (d) {
            case "112": case "999": case "000": case "933": return true;
            default: return false;
        }
    }

    /** "5551234567" → "(555) 123-4567". */
    static String pretty(String ten) {
        if (ten == null || ten.length() != 10) return ten == null ? "" : ten;
        return "(" + ten.substring(0, 3) + ") " + ten.substring(3, 6) + "-" + ten.substring(6);
    }
}
