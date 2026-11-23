package com.carter.reminders;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Reminders persisted as a JSON array in SharedPreferences. */
public final class Store {
    public static final class Item {
        public int id;
        public String title;
        public long when;
        Item(int id, String title, long when) { this.id = id; this.title = title; this.when = when; }
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("reminders", Context.MODE_PRIVATE); }

    public static synchronized List<Item> all(Context c) {
        List<Item> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("items", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Item(o.getInt("id"), o.getString("title"), o.getLong("when")));
            }
        } catch (Exception ignored) {}
        Collections.sort(out, (x, y) -> Long.compare(x.when, y.when));
        return out;
    }

    private static void save(Context c, List<Item> items) {
        JSONArray a = new JSONArray();
        try {
            for (Item it : items) a.put(new JSONObject().put("id", it.id).put("title", it.title).put("when", it.when));
        } catch (Exception ignored) {}
        prefs(c).edit().putString("items", a.toString()).commit();
    }

    public static synchronized Item add(Context c, String title, long when) {
        int id = prefs(c).getInt("next_id", 1);
        prefs(c).edit().putInt("next_id", id + 1).commit();
        List<Item> items = all(c);
        Item it = new Item(id, title, when);
        items.add(it);
        save(c, items);
        return it;
    }

    public static synchronized Item get(Context c, int id) {
        for (Item it : all(c)) if (it.id == id) return it;
        return null;
    }

    public static synchronized void remove(Context c, int id) {
        List<Item> items = all(c);
        for (int i = items.size() - 1; i >= 0; i--) if (items.get(i).id == id) items.remove(i);
        save(c, items);
    }

    public static synchronized void update(Context c, Item item) {
        List<Item> items = all(c);
        for (Item it : items) if (it.id == item.id) { it.title = item.title; it.when = item.when; }
        save(c, items);
    }
}
