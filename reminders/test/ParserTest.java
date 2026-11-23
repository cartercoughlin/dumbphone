import com.carter.reminders.Parser;
import java.time.LocalDateTime;

public class ParserTest {
    static int fail = 0;
    // Sunday 2026-11-22 10:15
    static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 22, 10, 15);

    static void t(String in, String title, String when) {
        Parser.Result r = Parser.parse(in, NOW);
        String got = r.when.toString();
        boolean ok = r.title.equals(title) && got.equals(when);
        if (!ok) fail++;
        System.out.printf("%s  %-48s -> [%s] %s%n", ok ? "ok  " : "FAIL", in, r.title, got + (ok ? "" : "   expected [" + title + "] " + when));
    }

    public static void main(String[] a) {
        t("Remind me to call mom tomorrow at 5", "Call mom", "2026-11-23T17:00");
        // Whisper output as transcribed on the phone (2026-11-23): ">>" mark, dropped "at", trailing period
        t(">> Call Mom Tomorrow 5.", "Call mom", "2026-11-23T17:00");
        t("[BLANK_AUDIO] water the plants friday 9", "Water the plants", "2026-11-27T09:00");
        t("remind me to call the pharmacy tomorrow at 2 p.m.", "Call the pharmacy", "2026-11-23T14:00");
        t("take out the trash tonight", "Take out the trash", "2026-11-22T20:00");
        t("remind me in 20 minutes to check the oven", "Check the oven", "2026-11-22T10:35");
        t("in an hour move the car", "Move the car", "2026-11-22T11:15");
        t("in half an hour start dinner", "Start dinner", "2026-11-22T10:45");
        t("remind me to pay rent on december 1st", "Pay rent", "2026-12-01T09:00");
        t("dentist appointment friday at 9 30 am", "Dentist appointment", "2026-11-27T09:30");
        t("call dad at five thirty", "Call dad", "2026-11-22T17:30");
        t("pick up kids at 3:15", "Pick up kids", "2026-11-22T15:15");
        t("water the plants", "Water the plants", "2026-11-22T11:00");
        t("Remind me to take my pills at 8", "Take my pills", "2026-11-22T20:00");
        t("Remind me to take my pills at 8 in the morning", "Take my pills", "2026-11-23T08:00");
        t("gym tomorrow morning", "Gym", "2026-11-23T09:00");
        t("remind me to email Sam next monday at noon", "Email sam", "2026-11-23T12:00");
        t("call the bank at 11", "Call the bank", "2026-11-22T11:00");
        t("meeting at 9", "Meeting", "2026-11-22T21:00");
        t("in 2 hours take medicine", "Take medicine", "2026-11-22T12:15");
        t("in a couple hours call back", "Call back", "2026-11-22T12:15");
        t("renew license on the 3rd", "Renew license", "2026-12-03T09:00");
        t("Mow the lawn this weekend", "Mow the lawn", "2026-11-28T09:00");
        t("buy 2 tickets tomorrow at 6 pm", "Buy 2 tickets", "2026-11-23T18:00");
        t("call grandma at 7 tonight", "Call grandma", "2026-11-22T19:00");
        t("remind me at 4:45 pm to leave", "Leave", "2026-11-22T16:45");
        t("doctor in 3 days", "Doctor", "2026-11-25T09:00");
        t("stretch at 530pm", "Stretch", "2026-11-22T17:30");
        t("quarter past 6 eat", "Eat", "2026-11-22T18:15");
        System.out.println(fail == 0 ? "ALL PASS" : fail + " FAILED");
        System.exit(fail == 0 ? 0 : 1);
    }
}
