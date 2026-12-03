package com.salazar.prompter;

import org.json.JSONException;
import org.json.JSONObject;

/** Um roteiro salvo. */
final class Script {
    long id;
    String title;
    String text;

    Script(long id, String title, String text) {
        this.id = id;
        this.title = title == null ? "" : title;
        this.text = text == null ? "" : text;
    }

    String displayTitle() {
        String t = title.trim();
        if (!t.isEmpty()) return t;
        String b = text.trim();
        if (b.isEmpty()) return "Sem título";
        return b.length() > 40 ? b.substring(0, 40) + "…" : b;
    }

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("title", title);
        o.put("text", text);
        return o;
    }

    static Script fromJson(JSONObject o) {
        return new Script(o.optLong("id", System.currentTimeMillis()), o.optString("title", ""), o.optString("text", ""));
    }
}
