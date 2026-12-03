package com.salazar.prompter;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Divide o roteiro em palavras e encontra, a partir do que o reconhecimento
 * de voz ouviu, em que ponto do texto o apresentador está.
 * Classe Java pura (sem dependências do Android) para poder ser testada.
 */
public final class TextMatcher {

    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+(?:['’-][\\p{L}\\p{N}]+)*");
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern NON_WORD = Pattern.compile("[^\\p{L}\\p{N}]");

    /** Palavras normalizadas (minúsculas, sem acento). */
    public final String[] words;
    /** Posição (em caracteres) onde cada palavra começa e termina no texto original. */
    public final int[] starts;
    public final int[] ends;

    public TextMatcher(String text) {
        ArrayList<String> w = new ArrayList<>();
        ArrayList<Integer> s = new ArrayList<>();
        ArrayList<Integer> e = new ArrayList<>();
        Matcher m = WORD.matcher(text == null ? "" : text);
        while (m.find()) {
            String n = norm(m.group());
            if (n.isEmpty()) continue;
            w.add(n);
            s.add(m.start());
            e.add(m.end());
        }
        words = w.toArray(new String[0]);
        starts = new int[s.size()];
        ends = new int[e.size()];
        for (int i = 0; i < starts.length; i++) {
            starts[i] = s.get(i);
            ends[i] = e.get(i);
        }
    }

    public int size() {
        return words.length;
    }

    public static int countWords(String text) {
        if (text == null) return 0;
        Matcher m = WORD.matcher(text);
        int c = 0;
        while (m.find()) c++;
        return c;
    }

    public static String norm(String s) {
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        n = MARKS.matcher(n).replaceAll("");
        return NON_WORD.matcher(n).replaceAll("");
    }

    /** Transforma a frase ouvida em lista de palavras normalizadas. */
    public static List<String> tokenize(String heard) {
        ArrayList<String> out = new ArrayList<>();
        if (heard == null) return out;
        Matcher m = WORD.matcher(heard);
        while (m.find()) {
            String n = norm(m.group());
            if (!n.isEmpty()) out.add(n);
        }
        return out;
    }

    /** Índice da palavra que contém (ou vem logo depois de) um caractere. */
    public int wordAtChar(int offset) {
        int lo = 0, hi = words.length - 1, ans = words.length;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (ends[mid] > offset) {
                ans = mid;
                hi = mid - 1;
            } else {
                lo = mid + 1;
            }
        }
        return ans;
    }

    static boolean similar(String a, String b) {
        if (a.equals(b)) return true;
        int la = a.length(), lb = b.length();
        int mn = Math.min(la, lb), mx = Math.max(la, lb);
        if (mn >= 4 && mx - mn <= 3 && (a.startsWith(b) || b.startsWith(a))) return true;
        if (mn < 3) return false;
        if (mx >= 7) return lev(a, b) <= 2;
        if (mx >= 4) return lev(a, b) <= 1;
        return false;
    }

    private static int lev(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        return prev[b.length()];
    }

    /** Palavras curtas ("de", "a", "que") valem menos na hora de decidir a posição. */
    private static float weight(String w) {
        int l = w.length();
        if (l >= 4) return 1f;
        if (l == 3) return 0.7f;
        return 0.4f;
    }

    /**
     * @param heard últimas palavras ouvidas (normalizadas), em ordem.
     * @param cur   índice da próxima palavra que o apresentador deve ler.
     * @return novo índice da próxima palavra a ler, ou -1 se não encontrou com segurança.
     */
    public int match(List<String> heard, int cur) {
        int k = heard.size();
        if (k == 0 || words.length == 0) return -1;
        String last = heard.get(k - 1);
        int lo = Math.max(0, cur - 4);
        int hi = Math.min(words.length - 1, cur + 40);
        float bestAdj = -1e9f;
        int best = -1;
        for (int pos = lo; pos <= hi; pos++) {
            if (!similar(words[pos], last)) continue;
            int prevCount = k - 1;
            int s0 = Math.max(0, pos - prevCount - 3);
            int m = pos - s0;
            float[][] dp = new float[prevCount + 1][m + 1];
            for (int i = 1; i <= prevCount; i++) {
                String h = heard.get(i - 1);
                for (int j = 1; j <= m; j++) {
                    float v = Math.max(dp[i - 1][j], dp[i][j - 1]);
                    String w = words[s0 + j - 1];
                    if (similar(h, w)) v = Math.max(v, dp[i - 1][j - 1] + weight(w));
                    dp[i][j] = v;
                }
            }
            float score = dp[prevCount][m] + weight(words[pos]);
            boolean confident = score >= 2.0f;
            boolean nearLongWord = words[pos].length() >= 5 && pos >= cur && pos <= cur + 2;
            if (!confident && !nearLongWord) continue;
            float adj = score - 0.04f * Math.abs(pos - cur) - (pos < cur - 1 ? 0.6f : 0f);
            if (adj > bestAdj) {
                bestAdj = adj;
                best = pos;
            }
        }
        return best < 0 ? -1 : best + 1;
    }
}
