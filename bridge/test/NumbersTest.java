package com.carter.bridge;

public class NumbersTest {
    static int pass, fail;

    static void eq(Object want, Object got, String what) {
        if (want == null ? got == null : want.equals(got)) pass++;
        else { fail++; System.out.println("FAIL " + what + ": want " + want + ", got " + got); }
    }

    public static void main(String[] a) {
        eq("5552344567", Numbers.usTen("(555) 234-4567"), "parens");
        eq("5552344567", Numbers.usTen("+1 555 234 4567"), "plus one");
        eq("5552344567", Numbers.usTen("1-555-234-4567"), "leading one");
        eq("5552344567", Numbers.usTen("555.234.4567"), "dots");
        eq(null, Numbers.usTen("+44 20 7946 0958"), "international");
        eq(null, Numbers.usTen("123-4567"), "seven digits");
        eq(null, Numbers.usTen("911"), "emergency");
        eq(null, Numbers.usTen("555-234-4567,,2"), "pause already");
        eq(null, Numbers.usTen("555-234-4567;ext"), "wait already");
        eq(null, Numbers.usTen("155-123-4567"), "area code starts with 1");
        eq(null, Numbers.usTen("555-023-4567"), "exchange starts with 0");
        eq(null, Numbers.usTen(null), "null");

        eq(true, Numbers.mustDialDirect("911"), "911");
        eq(true, Numbers.mustDialDirect("988"), "988");
        eq(true, Numbers.mustDialDirect("112"), "112");
        eq(true, Numbers.mustDialDirect(""), "empty");
        eq(false, Numbers.mustDialDirect("5552344567"), "normal");

        eq("(555) 234-4567", Numbers.pretty("5552344567"), "pretty");

        System.out.println(fail == 0 ? "all " + pass + " number tests passed" : fail + " failed, " + pass + " passed");
        if (fail > 0) System.exit(1);
    }
}
