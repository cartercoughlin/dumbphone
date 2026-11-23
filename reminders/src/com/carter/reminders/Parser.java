package com.carter.reminders;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns dictated text like "remind me to call mom tomorrow at 5" into a title + time. Pure Java, no Android deps. */
public final class Parser {
    public static final class Result {
        public final String title;
        public final LocalDateTime when;
        public final boolean timeGuessed; // true when no time/date was spoken and a default was used
        Result(String t, LocalDateTime w, boolean g) { title = t; when = w; timeGuessed = g; }
    }

    private static final Map<String, Integer> NUM = new HashMap<>();
    static {
        String[] ones = {"zero","one","two","three","four","five","six","seven","eight","nine","ten","eleven",
            "twelve","thirteen","fourteen","fifteen","sixteen","seventeen","eighteen","nineteen"};
        for (int i = 0; i < ones.length; i++) NUM.put(ones[i], i);
        NUM.put("twenty", 20); NUM.put("thirty", 30); NUM.put("forty", 40); NUM.put("fifty", 50);
        NUM.put("a", 1); NUM.put("an", 1); NUM.put("couple", 2); NUM.put("few", 3);
        NUM.put("first",1); NUM.put("second",2); NUM.put("third",3); NUM.put("fourth",4); NUM.put("fifth",5);
        NUM.put("sixth",6); NUM.put("seventh",7); NUM.put("eighth",8); NUM.put("ninth",9); NUM.put("tenth",10);
        NUM.put("eleventh",11); NUM.put("twelfth",12); NUM.put("thirteenth",13); NUM.put("fourteenth",14);
        NUM.put("fifteenth",15); NUM.put("sixteenth",16); NUM.put("seventeenth",17); NUM.put("eighteenth",18);
        NUM.put("nineteenth",19); NUM.put("twentieth",20); NUM.put("thirtieth",30);
    }
    private static final String[] MONTHS = {"jan","feb","mar","apr","may","jun","jul","aug","sep","oct","nov","dec"};
    private static final String[] DAYS = {"monday","tuesday","wednesday","thursday","friday","saturday","sunday"};

    private Parser() {}

    public static Result parse(String input, LocalDateTime now) {
        String s = " " + normalize(input) + " ";
        LocalDate date = null;
        LocalTime time = null;
        boolean meridiemKnown = false;
        Matcher m;

        // --- relative: "in 20 minutes", "in an hour", "in half an hour", "in 2 days"
        m = Pattern.compile(" in (?:about )?(?:a )?(half an|\\d+(?:\\.5)?|a|an) (minute|min|hour|hr|day|week)s? (?:and a half )?").matcher(s);
        if (m.find()) {
            String n = m.group(1);
            double q = n.equals("half an") ? 0.5 : (n.equals("a") || n.equals("an")) ? 1 : Double.parseDouble(n);
            if (m.group(0).contains("and a half")) q += 0.5;
            String u = m.group(2);
            long mins = (long) Math.round(q * (u.startsWith("min") ? 1 : u.startsWith("h") ? 60 : u.equals("day") ? 1440 : 10080));
            s = cut(s, m);
            LocalDateTime w = now.plusMinutes(mins).withSecond(0).withNano(0);
            if (u.equals("day") || u.equals("week")) { date = w.toLocalDate(); } else { return new Result(title(s), w, false); }
        }

        // --- time of day
        m = Pattern.compile(" (?:at |by |around )?(\\d{1,2})(?::(\\d{2}))? ?(am|pm)? ").matcher(s);
        Matcher best = null;
        while (m.find()) {
            String pre = s.substring(Math.max(0, m.start() - 12), m.start() + 1);
            // Whisper often drops "at" ("Call Mom Tomorrow 5."), so a bare number right after a day word counts too.
            boolean afterDay = pre.matches(".*(today|tomorrow|tonight|" + String.join("|", DAYS) + ") $");
            boolean hasCue = m.group(0).matches(" (at|by|around) .*") || m.group(2) != null || m.group(3) != null || afterDay;
            if (!hasCue || pre.matches(".*(the|on|of|" + String.join("|", MONTHS) + "[a-z]*) $")) continue; // "the 5th", "dec 5"
            int h = Integer.parseInt(m.group(1));
            if (h > 23) continue;
            best = m; break;
        }
        if (best != null) {
            int h = Integer.parseInt(best.group(1));
            int mi = best.group(2) == null ? 0 : Integer.parseInt(best.group(2));
            String ap = best.group(3);
            meridiemKnown = ap != null;
            if ("pm".equals(ap) && h < 12) h += 12;
            if ("am".equals(ap) && h == 12) h = 0;
            if (ap == null && h >= 1 && h <= 6) h += 12;           // "at 5" means 5pm
            time = LocalTime.of(h % 24, Math.min(mi, 59));
            s = cut(s, best);
        }
        m = Pattern.compile(" (?:at )?(noon|midday|midnight) ").matcher(s);
        if (time == null && m.find()) { time = m.group(1).equals("midnight") ? LocalTime.MIDNIGHT : LocalTime.NOON; s = cut(s, m); }

        // --- day words
        m = Pattern.compile(" (?:the )?day after tomorrow ").matcher(s);
        if (m.find()) { date = now.toLocalDate().plusDays(2); s = cut(s, m); }
        m = Pattern.compile(" tomorrow ").matcher(s);
        if (date == null && m.find()) { date = now.toLocalDate().plusDays(1); s = cut(s, m); }
        m = Pattern.compile(" (today|tonight) ").matcher(s);
        if (date == null && m.find()) {
            date = now.toLocalDate();
            if (m.group(1).equals("tonight")) meridiemKnown = true;
            if (m.group(1).equals("tonight") && time == null) time = LocalTime.of(20, 0);
            if (m.group(1).equals("tonight") && time != null && time.getHour() < 12) time = time.plusHours(12);
            s = cut(s, m);
        }
        m = Pattern.compile(" (?:on |this |next )?(" + String.join("|", DAYS) + ")s? ").matcher(s);
        if (date == null && m.find()) {
            DayOfWeek d = DayOfWeek.valueOf(m.group(1).toUpperCase(Locale.US));
            date = now.toLocalDate().with(TemporalAdjusters.next(d));
            s = cut(s, m);
        }
        m = Pattern.compile(" next week ").matcher(s);
        if (date == null && m.find()) { date = now.toLocalDate().with(TemporalAdjusters.next(DayOfWeek.MONDAY)); s = cut(s, m); }
        m = Pattern.compile(" (?:this )?weekend ").matcher(s);
        if (date == null && m.find()) { date = now.toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY)); s = cut(s, m); }

        // --- month + day: "december 3", "dec 3rd", "3rd of december", "on the 5th"
        String mon = "(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?";
        m = Pattern.compile(" (?:on )?" + mon + " (?:the )?(\\d{1,2})(?:st|nd|rd|th)? ").matcher(s);
        if (date == null && m.find()) { date = monthDay(now, idx(m.group(1)), Integer.parseInt(m.group(2))); s = cut(s, m); }
        m = Pattern.compile(" (?:on )?(?:the )?(\\d{1,2})(?:st|nd|rd|th)? of " + mon + " ").matcher(s);
        if (date == null && m.find()) { date = monthDay(now, idx(m.group(2)), Integer.parseInt(m.group(1))); s = cut(s, m); }
        m = Pattern.compile(" on the (\\d{1,2})(?:st|nd|rd|th)? ").matcher(s);
        if (date == null && m.find()) {
            int d = Integer.parseInt(m.group(1));
            LocalDate c = now.toLocalDate();
            try { c = c.withDayOfMonth(d); if (!c.isAfter(now.toLocalDate())) c = c.plusMonths(1).withDayOfMonth(d); } catch (Exception e) { c = null; }
            if (c != null) { date = c; s = cut(s, m); }
        }

        // --- part of day
        m = Pattern.compile(" (?:in the |this )?(morning|afternoon|evening|night) ").matcher(s);
        if (m.find()) {
            String p = m.group(1);
            meridiemKnown = true;
            if (time == null) time = LocalTime.of(p.equals("morning") ? 9 : p.equals("afternoon") ? 14 : p.equals("evening") ? 18 : 20, 0);
            else if (!p.equals("morning") && time.getHour() < 12) time = time.plusHours(12);
            else if (p.equals("morning") && time.getHour() >= 12 && time.getHour() < 18) time = time.minusHours(12);
            s = cut(s, m);
        }

        boolean guessed = false;
        LocalDateTime when;
        if (date == null && time == null) {
            guessed = true;
            when = now.plusHours(1).withMinute(0).withSecond(0).withNano(0);
        } else if (date == null) {
            when = LocalDateTime.of(now.toLocalDate(), time);
            if (!when.isAfter(now)) {
                // "at 9" said at 10am -> 9pm today if plausible, else tomorrow
                if (time.getHour() < 12 && !meridiemKnown && LocalDateTime.of(now.toLocalDate(), time.plusHours(12)).isAfter(now))
                    when = when.plusHours(12);
                else when = when.plusDays(1);
            }
        } else {
            when = LocalDateTime.of(date, time == null ? LocalTime.of(9, 0) : time);
        }
        return new Result(title(s), when, guessed);
    }

    static String normalize(String in) {
        String s = in.toLowerCase(Locale.US).replace('’', '\'');
        // Whisper transcript noise: speaker-change marks (">> call mom") and tags ("[BLANK_AUDIO]", "(music)").
        s = s.replaceAll("\\[[^\\]]*\\]|\\([^)]*\\)", " ").replaceAll("[<>*]+", " ");
        s = s.replaceAll("\\b([ap])\\.? ?m\\b\\.?", "$1m");          // p.m. / p m -> pm
        s = s.replaceAll("o'clock|oclock", "");
        s = s.replaceAll("[,!?;\"]", " ").replaceAll("\\.(?!\\d)", " ");
        s = s.replaceAll("\\s+", " ").trim();
        // number words -> digits ("twenty five" -> 25, "five thirty" -> 5 30)
        String[] w = s.split(" ");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < w.length; i++) {
            Integer v = NUM.get(w[i]);
            boolean article = w[i].equals("a") || w[i].equals("an") || w[i].equals("couple") || w[i].equals("few");
            if (v != null && article) {
                // keep "a"/"an" as words unless followed by a unit ("an hour" handled by regex); "couple/few" before unit -> number
                if ((w[i].equals("couple") || w[i].equals("few")) && i + 2 < w.length && w[i + 1].equals("of")) { out.append(v).append(' '); i++; continue; }
                if ((w[i].equals("couple") || w[i].equals("few")) && i + 1 < w.length && w[i + 1].matches("(minute|min|hour|day|week)s?")) { out.append(v).append(' '); continue; }
                out.append(w[i]).append(' '); continue;
            }
            if (v != null) {
                if (v >= 20 && v % 10 == 0 && i + 1 < w.length && NUM.containsKey(w[i + 1]) && NUM.get(w[i + 1]) < 10 && !w[i + 1].matches("a|an")) { v += NUM.get(w[i + 1]); i++; }
                out.append(v).append(' ');
            } else if (w[i].equals("oh") && i + 1 < w.length && NUM.containsKey(w[i + 1]) && NUM.get(w[i + 1]) < 10) {
                out.append('0').append(NUM.get(w[++i])).append(' ');
            } else out.append(w[i]).append(' ');
        }
        s = out.toString().trim();
        s = s.replaceAll("\\b(\\d{1,2}) (?:and )?(?:a )?half (?=hour)", "$1.5 ");
        s = s.replaceAll("\\b(\\d{1,2}) (\\d{2})\\b(?! (?:minute|min|hour|day|week))", "$1:$2"); // "5 30" -> "5:30"
        s = s.replaceAll("\\b(\\d{1,2}) (0\\d)\\b", "$1:$2");                                   // "5 05"
        s = s.replaceAll("\\b(\\d{1,2})(\\d{2}) ?(am|pm)\\b", "$1:$2 $3");                     // "530pm"
        s = s.replaceAll("\\b(\\d{1,2}(?::\\d{2})?)(am|pm)\\b", "$1 $2");
        s = s.replaceAll("\\bhalf past (\\d{1,2})\\b", "$1:30").replaceAll("\\bquarter past (\\d{1,2})\\b", "$1:15");
        Matcher q = Pattern.compile("\\bquarter (?:to|till) (\\d{1,2})\\b").matcher(s);
        if (q.find()) s = q.replaceFirst((Integer.parseInt(q.group(1)) + 11) % 12 + 1 + ":45").replaceFirst(" ?\\b0:45", "12:45");
        return s;
    }

    private static String title(String s) {
        String t = s.trim().replaceAll("\\s+", " ");
        t = t.replaceFirst("^(hey )?(please )?(set (a|an) )?(reminder|remind me|remind)( me)?( to| that| about| for)?( ?i need to| ?to)? ?", "");
        t = t.replaceFirst("^(i need to|i have to|i gotta|don't forget to|dont forget to) ", "");
        t = t.replaceAll("\\s+(to|at|on|by|in|for|and)$", "").trim();
        if (t.isEmpty()) return "Reminder";
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    private static String cut(String s, Matcher m) { return s.substring(0, m.start()) + " " + s.substring(m.end()); }
    private static int idx(String mon) { for (int i = 0; i < 12; i++) if (mon.startsWith(MONTHS[i])) return i + 1; return 1; }
    private static LocalDate monthDay(LocalDateTime now, int month, int day) {
        try {
            LocalDate d = LocalDate.of(now.getYear(), month, day);
            return d.isBefore(now.toLocalDate()) ? d.plusYears(1) : d;
        } catch (Exception e) { return null; }
    }
}
