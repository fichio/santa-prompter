package com.salazar.prompter;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Salva e carrega os roteiros num arquivo JSON interno do app. */
final class Store {
    private static final String FILE = "scripts.json";

    private Store() {
    }

    static List<Script> load(Context c) {
        List<Script> out = new ArrayList<>();
        File f = new File(c.getFilesDir(), FILE);
        if (!f.exists()) return out;
        try (InputStream in = new FileInputStream(f)) {
            String json = new String(readAll(in), StandardCharsets.UTF_8);
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) out.add(Script.fromJson(o));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    static void save(Context c, List<Script> list) {
        try {
            JSONArray arr = new JSONArray();
            for (Script s : list) arr.put(s.toJson());
            File tmp = new File(c.getFilesDir(), FILE + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(arr.toString().getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            File dst = new File(c.getFilesDir(), FILE);
            if (!tmp.renameTo(dst)) {
                try (FileOutputStream out = new FileOutputStream(dst)) {
                    out.write(arr.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
        } catch (Exception ignored) {
        }
    }

    static byte[] readAll(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        return bo.toByteArray();
    }

    static Script find(List<Script> list, long id) {
        for (Script s : list) if (s.id == id) return s;
        return null;
    }

    static int indexOf(List<Script> list, long id) {
        for (int i = 0; i < list.size(); i++) if (list.get(i).id == id) return i;
        return -1;
    }

    static Script sample() {
        String t = "Bem-vindo ao Santa Prompter!\n\n"
                + "Este é um roteiro de exemplo. Toque em Play para rolar o texto na velocidade escolhida, "
                + "ou ative o modo voz para que o texto avance sozinho enquanto você lê em voz alta.\n\n"
                + "A faixa marcada com as setas é a linha dos olhos. Mantenha o olhar nela, "
                + "perto da lente da câmera, e o texto vem até você.\n\n"
                + "Para controlar à distância, use um controle Bluetooth de apresentação ou de selfie, "
                + "ou abra no navegador de outro celular o endereço que aparece na barra de cima.\n\n"
                + "Toque na tela para mostrar os controles. Bom trabalho!";
        return new Script(System.currentTimeMillis(), "Exemplo: como usar", t);
    }
}
