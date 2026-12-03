package com.salazar.prompter;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Editor de roteiro. */
public class EditorActivity extends Activity {

    static final String EXTRA_ID = "id";

    private EditText title, body;
    private TextView meta;
    private long id;
    private Settings settings;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        settings = Settings.load(this);
        id = getIntent().getLongExtra(EXTRA_ID, -1);
        Script sc = id >= 0 ? Store.find(Store.load(this), id) : null;

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(Ui.BG);
        int p = Ui.dp(this, 16);
        col.setPadding(p, p, p, p);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView h = Ui.text(this, sc == null ? "Novo roteiro" : "Editar roteiro", 22, Ui.TEXT);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(h, new LinearLayout.LayoutParams(0, -2, 1));
        Button save = Ui.button(this, "Salvar", Ui.CARD2);
        save.setOnClickListener(v -> {
            save();
            finish();
        });
        top.addView(save, new LinearLayout.LayoutParams(-2, Ui.dp(this, 44)));
        col.addView(top);

        title = new EditText(this);
        title.setHint("Título");
        title.setSingleLine(true);
        title.setTextColor(Ui.TEXT);
        title.setHintTextColor(Ui.MUTED);
        title.setTextSize(18);
        title.setBackground(Ui.round(Ui.CARD, Ui.dp(this, 12)));
        title.setPadding(p, Ui.dp(this, 12), p, Ui.dp(this, 12));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.topMargin = Ui.dp(this, 14);
        col.addView(title, tl);

        body = new EditText(this);
        body.setHint("Cole ou digite o texto do roteiro aqui…");
        body.setGravity(Gravity.TOP | Gravity.START);
        body.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        body.setTextColor(Ui.TEXT);
        body.setHintTextColor(Ui.MUTED);
        body.setTextSize(17);
        body.setLineSpacing(0, 1.2f);
        body.setBackground(Ui.round(Ui.CARD, Ui.dp(this, 12)));
        body.setPadding(p, p, p, p);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, 0, 1);
        bl.topMargin = Ui.dp(this, 10);
        col.addView(body, bl);

        meta = Ui.text(this, "", 13, Ui.MUTED);
        meta.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        col.addView(meta);

        Button read = Ui.button(this, "▶ Salvar e ler no teleprompter", Ui.ACCENT);
        read.setOnClickListener(v -> {
            save();
            List<Script> l = Store.load(this);
            int idx = Store.indexOf(l, id);
            if (idx >= 0) {
                Intent i = new Intent(this, PrompterActivity.class);
                i.putExtra(PrompterActivity.EXTRA_INDEX, idx);
                startActivity(i);
            }
            finish();
        });
        col.addView(read, new LinearLayout.LayoutParams(-1, Ui.dp(this, 52)));

        if (sc != null) {
            title.setText(sc.title);
            body.setText(sc.text);
        }
        body.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int st, int c, int a) {
            }

            @Override
            public void onTextChanged(CharSequence s, int st, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateMeta();
            }
        });
        updateMeta();
        setContentView(col);
    }

    private void updateMeta() {
        int w = TextMatcher.countWords(body.getText().toString());
        int secs = Math.round(w * 60f / Math.max(40, settings.wpm));
        meta.setText(w + " palavras · ~" + Settings.fmtTime(secs) + " a " + settings.wpm + " palavras/min");
    }

    private void save() {
        String t = title.getText().toString();
        String x = body.getText().toString();
        if (t.trim().isEmpty() && x.trim().isEmpty()) return;
        List<Script> l = Store.load(this);
        Script sc = id >= 0 ? Store.find(l, id) : null;
        if (sc == null) {
            id = System.currentTimeMillis();
            l.add(new Script(id, t, x));
        } else {
            sc.title = t;
            sc.text = x;
        }
        Store.save(this, l);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        save();
        super.onBackPressed();
    }
}
