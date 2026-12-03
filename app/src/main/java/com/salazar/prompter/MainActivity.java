package com.salazar.prompter;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Lista de roteiros. */
public class MainActivity extends Activity {

    private static final int REQ_IMPORT = 11;

    private List<Script> scripts;
    private LinearLayout list;
    private Settings settings;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        sv.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 18);
        col.setPadding(p, p, p, p * 2);
        sv.addView(col);

        TextView title = Ui.text(this, "Santa Prompter", 28, Ui.TEXT);
        title.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        col.addView(title);
        TextView sub = Ui.text(this, "Seus roteiros. Toque para ler no teleprompter.", 14, Ui.MUTED);
        sub.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 16));
        col.addView(sub);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button add = Ui.button(this, "+ Novo roteiro", Ui.ACCENT);
        add.setOnClickListener(v -> openEditor(-1));
        Button imp = Ui.button(this, "Importar .txt", Ui.CARD2);
        imp.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("text/*");
            try {
                startActivityForResult(i, REQ_IMPORT);
            } catch (Exception e) {
                Toast.makeText(this, "Nenhum gerenciador de arquivos encontrado", Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1);
        lp1.rightMargin = Ui.dp(this, 8);
        actions.addView(add, lp1);
        actions.addView(imp, new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1));
        col.addView(actions);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, Ui.dp(this, 16), 0, 0);
        col.addView(list);

        setContentView(sv);
        handleShare(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleShare(intent);
        render();
    }

    /** Recebe texto compartilhado de outro app (WhatsApp, Docs, Notas...). */
    private void handleShare(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return;
        String text = i.getStringExtra(Intent.EXTRA_TEXT);
        if (text == null || text.trim().isEmpty()) return;
        String subject = i.getStringExtra(Intent.EXTRA_SUBJECT);
        List<Script> l = Store.load(this);
        l.add(new Script(System.currentTimeMillis(), subject == null ? "Texto recebido" : subject, text));
        Store.save(this, l);
        i.setAction(Intent.ACTION_MAIN);
        Toast.makeText(this, "Roteiro adicionado", Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        settings = Settings.load(this);
        scripts = Store.load(this);
        if (scripts.isEmpty()) {
            scripts.add(Store.sample());
            Store.save(this, scripts);
        }
        list.removeAllViews();
        for (int i = 0; i < scripts.size(); i++) list.addView(card(i));
    }

    private View card(final int i) {
        Script sc = scripts.get(i);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.bg(this, Ui.CARD, 16));
        int p = Ui.dp(this, 16);
        c.setPadding(p, p, p, Ui.dp(this, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.dp(this, 12);
        c.setLayoutParams(lp);

        TextView t = Ui.text(this, (i + 1) + ". " + sc.displayTitle(), 18, Ui.TEXT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        c.addView(t);

        int words = TextMatcher.countWords(sc.text);
        int secs = Math.round(words * 60f / Math.max(40, settings.wpm));
        TextView meta = Ui.text(this, words + " palavras · ~" + Settings.fmtTime(secs) + " a " + settings.wpm + " palavras/min", 13, Ui.MUTED);
        meta.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 6));
        c.addView(meta);

        String prev = sc.text.trim().replace('\n', ' ');
        if (prev.length() > 120) prev = prev.substring(0, 120) + "…";
        TextView pv = Ui.text(this, prev, 14, 0xFFC9CDD2);
        pv.setMaxLines(2);
        c.addView(pv);

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.END);
        row.setPadding(0, Ui.dp(this, 10), 0, 0);
        Button read = Ui.button(this, "▶ Ler", Ui.ACCENT);
        read.setOnClickListener(v -> openPrompter(i));
        Button edit = Ui.button(this, "✎ Editar", Ui.CARD2);
        edit.setOnClickListener(v -> openEditor(sc.id));
        Button more = Ui.button(this, "⋯", Ui.CARD2);
        more.setOnClickListener(v -> menu(i));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, Ui.dp(this, 42));
        bl.leftMargin = Ui.dp(this, 8);
        row.addView(more, bl);
        row.addView(edit, new LinearLayout.LayoutParams(bl));
        row.addView(read, new LinearLayout.LayoutParams(bl));
        c.addView(row);

        c.setOnClickListener(v -> openPrompter(i));
        return c;
    }

    private void menu(final int i) {
        String[] items = {"Duplicar", "Mover para cima", "Mover para baixo", "Excluir"};
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(scripts.get(i).displayTitle())
                .setItems(items, (d, which) -> {
                    Script sc = scripts.get(i);
                    switch (which) {
                        case 0:
                            scripts.add(i + 1, new Script(System.currentTimeMillis(), sc.title + " (cópia)", sc.text));
                            break;
                        case 1:
                            if (i > 0) scripts.add(i - 1, scripts.remove(i));
                            break;
                        case 2:
                            if (i < scripts.size() - 1) scripts.add(i + 1, scripts.remove(i));
                            break;
                        case 3:
                            confirmDelete(i);
                            return;
                        default:
                            break;
                    }
                    Store.save(this, scripts);
                    render();
                })
                .show();
    }

    private void confirmDelete(final int i) {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Excluir roteiro?")
                .setMessage(scripts.get(i).displayTitle())
                .setPositiveButton("Excluir", (d, w) -> {
                    scripts.remove(i);
                    Store.save(this, scripts);
                    render();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void openEditor(long id) {
        Intent i = new Intent(this, EditorActivity.class);
        i.putExtra(EditorActivity.EXTRA_ID, id);
        startActivity(i);
    }

    private void openPrompter(int index) {
        Intent i = new Intent(this, PrompterActivity.class);
        i.putExtra(PrompterActivity.EXTRA_INDEX, index);
        startActivity(i);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_IMPORT || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) return;
            String text = new String(Store.readAll(in), StandardCharsets.UTF_8);
            if (text.startsWith("﻿")) text = text.substring(1);
            String name = "Importado";
            try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    name = c.getString(0);
                    int dot = name.lastIndexOf('.');
                    if (dot > 0) name = name.substring(0, dot);
                }
            }
            List<Script> l = Store.load(this);
            l.add(new Script(System.currentTimeMillis(), name, text));
            Store.save(this, l);
            Toast.makeText(this, "Roteiro importado", Toast.LENGTH_SHORT).show();
            render();
        } catch (Exception e) {
            Toast.makeText(this, "Não consegui ler o arquivo", Toast.LENGTH_SHORT).show();
        }
    }
}
