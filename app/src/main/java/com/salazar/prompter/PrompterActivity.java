package com.salazar.prompter;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Tela do teleprompter. */
public class PrompterActivity extends Activity
        implements PrompterView.Listener, SpeechFollower.Listener, RemoteServer.Api {

    static final String EXTRA_INDEX = "index";
    private static final int REQ_MIC = 7;

    private static final int A_NONE = 0, A_PLAY = 1, A_FWD = 2, A_BACK = 3, A_NEXT = 4, A_PREV = 5,
            A_FASTER = 6, A_SLOWER = 7, A_TOP = 8, A_VOICE = 9, A_MIRROR = 10;

    private Settings s;
    private List<Script> scripts = new ArrayList<>();
    private int index;

    private FrameLayout stage;
    private PrompterView pv;
    private TextView countdownView, flashView, infoView, voiceView;
    private LinearLayout topBar;
    private View controls;
    private ScrollView panel;
    private Button playBtn, voiceBtn, speedBtn;

    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean playing;
    private boolean pendingPlay;
    private long lastNanos;
    private float speed;
    private float elapsedSec;
    private int lastShownSec = -1;
    private int countdownLeft;
    private boolean frameRunning;
    private boolean controlsVisible = true;

    private TextMatcher matcher = new TextMatcher("");
    private int wordIdx;
    private float targetScroll;

    private SpeechFollower follower;
    private String voiceStatus = "";
    private RemoteServer server;
    private String remoteUrl;

    private int keyAction = A_NONE;
    private boolean longFired;

    // ------------------------------------------------------------------ ciclo de vida

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
        s = Settings.load(this);
        scripts = Store.load(this);
        if (scripts.isEmpty()) {
            finish();
            return;
        }
        follower = new SpeechFollower(this, this);
        buildUi();
        applySettings(true);
        index = Settings.clamp(getIntent().getIntExtra(EXTRA_INDEX, 0), 0, scripts.size() - 1);
        loadScript(index);
        hideSystemUi();
    }

    @Override
    protected void onStart() {
        super.onStart();
        startServerIfEnabled();
    }

    @Override
    protected void onResume() {
        super.onResume();
        frameRunning = true;
        lastNanos = 0;
        Choreographer.getInstance().postFrameCallback(frame);
        hideSystemUi();
    }

    @Override
    protected void onPause() {
        super.onPause();
        pause();
        frameRunning = false;
        Choreographer.getInstance().removeFrameCallback(frame);
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopServer();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (follower != null) follower.stop();
        h.removeCallbacksAndMessages(null);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        hideSystemUi();
    }

    @SuppressWarnings("deprecation")
    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (panel.getVisibility() == View.VISIBLE) {
            panel.setVisibility(View.GONE);
            return;
        }
        super.onBackPressed();
    }

    // ------------------------------------------------------------------ interface

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);

        // "palco": tudo que o apresentador lê (é espelhado junto)
        stage = new FrameLayout(this);
        pv = new PrompterView(this);
        pv.setListener(this);
        stage.addView(pv, new FrameLayout.LayoutParams(-1, -1));

        countdownView = Ui.text(this, "", 160, 0xFFFFFFFF);
        countdownView.setTypeface(Typeface.DEFAULT_BOLD);
        countdownView.setGravity(Gravity.CENTER);
        countdownView.setBackgroundColor(0xB3000000);
        countdownView.setVisibility(View.GONE);
        stage.addView(countdownView, new FrameLayout.LayoutParams(-1, -1));

        flashView = Ui.text(this, "", 22, 0xFFFFFFFF);
        flashView.setTypeface(Typeface.DEFAULT_BOLD);
        flashView.setBackground(Ui.round(0xE6202228, Ui.dp(this, 14)));
        flashView.setPadding(Ui.dp(this, 18), Ui.dp(this, 10), Ui.dp(this, 18), Ui.dp(this, 10));
        flashView.setVisibility(View.GONE);
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        flp.bottomMargin = Ui.dp(this, 96);
        stage.addView(flashView, flp);
        root.addView(stage, new FrameLayout.LayoutParams(-1, -1));

        // barra de informações (operador)
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.VERTICAL);
        topBar.setBackgroundColor(0xD9000000);
        topBar.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        infoView = Ui.text(this, "", 14, Ui.TEXT);
        infoView.setSingleLine(true);
        infoView.setEllipsize(TextUtils.TruncateAt.END);
        voiceView = Ui.text(this, "", 13, Ui.MUTED);
        voiceView.setSingleLine(true);
        voiceView.setEllipsize(TextUtils.TruncateAt.END);
        topBar.addView(infoView);
        topBar.addView(voiceView);
        root.addView(topBar, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // barra de controles
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setBackgroundColor(0xD9000000);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        addBarButton(bar, "⏮", "Roteiro anterior", v -> loadScript(index - 1));
        addBarButton(bar, "▲", "Voltar", v -> step(-1));
        playBtn = addBarButton(bar, "▶  Play", null, v -> togglePlay());
        playBtn.setBackground(Ui.bg(this, Ui.ACCENT, 12));
        addBarButton(bar, "▼", "Avançar", v -> step(1));
        addBarButton(bar, "⏭", "Próximo roteiro", v -> loadScript(index + 1));
        addBarButton(bar, "−", "Mais devagar", v -> changeSpeed(-1));
        speedBtn = addBarButton(bar, "", null, v -> showPanel());
        addBarButton(bar, "+", "Mais rápido", v -> changeSpeed(1));
        voiceBtn = addBarButton(bar, "🎙 Voz", null, v -> toggleVoice());
        addBarButton(bar, "⇅ Início", null, v -> goTop());
        addBarButton(bar, "⚙ Ajustes", null, v -> showPanel());
        addBarButton(bar, "📱 Controle", null, v -> showRemoteHelp());
        addBarButton(bar, "✕", "Sair", v -> finish());
        hs.addView(bar);
        controls = hs;
        root.addView(hs, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        // painel de ajustes
        panel = new ScrollView(this);
        panel.setBackgroundColor(0xF2141519);
        panel.setVisibility(View.GONE);
        int pw = Math.min(getResources().getDisplayMetrics().widthPixels, Ui.dp(this, 390));
        root.addView(panel, new FrameLayout.LayoutParams(pw, -1, Gravity.END));

        setContentView(root);
    }

    private Button addBarButton(LinearLayout bar, String text, String desc, View.OnClickListener l) {
        Button b = Ui.button(this, text, Ui.CARD2);
        b.setOnClickListener(v -> {
            l.onClick(v);
            scheduleHide();
        });
        if (desc != null) b.setContentDescription(desc);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, Ui.dp(this, 48));
        lp.rightMargin = Ui.dp(this, 6);
        bar.addView(b, lp);
        return b;
    }

    private void updateControls() {
        playBtn.setText(playing ? "❚❚  Pausar" : "▶  Play");
        voiceBtn.setText(s.voice ? "🎙 Voz: ON" : "🎙 Voz: OFF");
        voiceBtn.setBackground(Ui.bg(this, s.voice ? 0xFF1F6F43 : Ui.CARD2, 12));
        speedBtn.setText(s.speedLabel());
        updateInfo();
    }

    private void updateInfo() {
        if (scripts.isEmpty()) return;
        Script sc = scripts.get(index);
        int total = Math.round(s.secondsFor(matcher.size()));
        String t = (index + 1) + "/" + scripts.size() + " · " + sc.displayTitle()
                + "   ⏱ " + Settings.fmtTime((int) elapsedSec) + " / ~" + Settings.fmtTime(total);
        infoView.setText(t);
        String r;
        if (!s.remote) r = "Controle pelo celular desligado";
        else if (remoteUrl != null) r = "📱 Controle: " + remoteUrl;
        else r = "📱 Conecte a um Wi-Fi (ou ligue o roteador do celular) para o controle remoto";
        if (s.voice) r = "🎙 " + (playing ? voiceStatus : "Voz pronta — dê Play para começar a ouvir") + "   " + r;
        voiceView.setText(r);
    }

    private void showControls() {
        controlsVisible = true;
        topBar.setVisibility(View.VISIBLE);
        controls.setVisibility(View.VISIBLE);
        scheduleHide();
    }

    private void hideControls() {
        controlsVisible = false;
        topBar.setVisibility(View.GONE);
        controls.setVisibility(View.GONE);
    }

    private final Runnable autoHide = () -> {
        if (playing && panel.getVisibility() != View.VISIBLE) hideControls();
    };

    private void scheduleHide() {
        h.removeCallbacks(autoHide);
        if (playing) h.postDelayed(autoHide, 3500);
    }

    private final Runnable hideFlash = () -> flashView.setVisibility(View.GONE);

    private void flash(String msg) {
        flashView.setText(msg);
        flashView.setVisibility(View.VISIBLE);
        h.removeCallbacks(hideFlash);
        h.postDelayed(hideFlash, 1800);
    }

    // ------------------------------------------------------------------ rolagem

    private final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long now) {
            if (!frameRunning) return;
            float dt = lastNanos == 0 ? 0f : (now - lastNanos) / 1e9f;
            lastNanos = now;
            if (dt > 0.1f) dt = 0.1f;
            if (playing && countdownLeft <= 0 && !pv.isDragging()) {
                elapsedSec += dt;
                if (s.voice) {
                    float cur = pv.getScroll();
                    float diff = targetScroll - cur;
                    if (Math.abs(diff) > 0.5f) pv.setScroll(cur + diff * Math.min(1f, dt * 4f));
                } else {
                    pv.setScroll(pv.getScroll() + speed * dt);
                    pv.setReadUpTo(pv.charAtScroll(pv.getScroll()));
                    if (pv.getMaxScroll() > 0 && pv.getScroll() >= pv.getMaxScroll() - 0.5f) {
                        pause();
                        flash("Fim do roteiro");
                    }
                }
                int sec = (int) elapsedSec;
                if (sec != lastShownSec) {
                    lastShownSec = sec;
                    updateInfo();
                }
            }
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    private void recomputeSpeed() {
        speed = pv.getMaxScroll() / s.secondsFor(matcher.size());
    }

    private void loadScript(int i) {
        if (scripts.isEmpty()) return;
        if (i < 0) i = scripts.size() - 1;
        if (i >= scripts.size()) i = 0;
        pause();
        index = i;
        Script sc = scripts.get(i);
        matcher = new TextMatcher(sc.text);
        pv.setText(sc.text);
        pv.setReadUpTo(0);
        targetScroll = 0;
        wordIdx = 0;
        elapsedSec = 0;
        lastShownSec = -1;
        recomputeSpeed();
        updateControls();
        flash((i + 1) + "/" + scripts.size() + " · " + sc.displayTitle());
    }

    private void togglePlay() {
        if (playing) pause();
        else play();
    }

    private void play() {
        if (scripts.isEmpty()) return;
        if (s.voice && !hasMic()) {
            pendingPlay = true;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        if (pv.getMaxScroll() > 0 && pv.getScroll() >= pv.getMaxScroll() - 1) {
            pv.setScroll(0);
            syncAfterManualMove();
            elapsedSec = 0;
        }
        playing = true;
        countdownLeft = s.countdownSeconds();
        if (countdownLeft > 0) tickCountdown();
        else beginRolling();
        updateControls();
        scheduleHide();
    }

    private final Runnable countdownTick = () -> {
        countdownLeft--;
        if (countdownLeft <= 0) {
            countdownView.setVisibility(View.GONE);
            beginRolling();
        } else {
            tickCountdown();
        }
    };

    private void tickCountdown() {
        countdownView.setText(String.valueOf(countdownLeft));
        countdownView.setVisibility(View.VISIBLE);
        h.removeCallbacks(countdownTick);
        h.postDelayed(countdownTick, 1000);
    }

    private void beginRolling() {
        lastNanos = 0;
        if (s.voice) startVoice();
    }

    private void pause() {
        boolean was = playing;
        playing = false;
        countdownLeft = 0;
        h.removeCallbacks(countdownTick);
        if (countdownView != null) countdownView.setVisibility(View.GONE);
        stopVoice();
        if (playBtn != null) updateControls();
        if (was) h.removeCallbacks(autoHide);
    }

    private void step(int dir) {
        pv.setScroll(pv.getScroll() + dir * pv.lineHeight() * 3f);
        syncAfterManualMove();
    }

    private void goTop() {
        pv.setScroll(0);
        elapsedSec = 0;
        lastShownSec = -1;
        syncAfterManualMove();
        flash("Início do roteiro");
    }

    private void syncAfterManualMove() {
        targetScroll = pv.getScroll();
        int ch = pv.charAtScroll(pv.getScroll());
        wordIdx = Math.min(matcher.size(), matcher.wordAtChar(ch));
        pv.setReadUpTo(ch);
        updateInfo();
    }

    private void changeSpeed(int dir) {
        if (s.mode == 0) s.wpm = Settings.clamp(s.wpm + 10 * dir, 40, 320);
        else s.durationSec = Settings.clamp(s.durationSec - 5 * dir, 10, 3600);
        applySettings(false);
        flash(s.speedLabel());
    }

    private void changeFont(int delta) {
        s.textSizeSp = Settings.clamp(s.textSizeSp + delta, 16, 160);
        applySettings(true);
        flash("Fonte " + s.textSizeSp);
    }

    private void applySettings(boolean relayout) {
        s.save(this);
        stage.setScaleX(s.mirrorH ? -1f : 1f);
        stage.setScaleY(s.mirrorV ? -1f : 1f);
        if (relayout) pv.apply(s);
        recomputeSpeed();
        updateControls();
    }

    // ------------------------------------------------------------------ voz

    private boolean hasMic() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void toggleVoice() {
        s.voice = !s.voice;
        if (s.voice && !hasMic()) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
        }
        if (playing && countdownLeft <= 0) {
            if (s.voice) startVoice();
            else stopVoice();
        }
        applySettings(false);
        flash(s.voice ? "Modo voz ligado: o texto segue a sua fala" : "Modo voz desligado: rolagem automática");
    }

    private void startVoice() {
        if (!hasMic()) return;
        targetScroll = pv.getScroll();
        syncAfterManualMove();
        voiceStatus = "Iniciando microfone…";
        follower.start(s.lang(), s.muteBeeps);
        updateInfo();
    }

    private void stopVoice() {
        if (follower != null && follower.isRunning()) follower.stop();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        if (requestCode != REQ_MIC) return;
        boolean ok = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
        if (!ok) {
            s.voice = false;
            applySettings(false);
            flash("Sem permissão de microfone: modo voz desligado");
            pendingPlay = false;
            return;
        }
        if (pendingPlay) {
            pendingPlay = false;
            play();
        } else if (playing && s.voice) {
            startVoice();
        }
    }

    @Override
    public void onHeard(List<String> words) {
        if (!playing || !s.voice || countdownLeft > 0 || matcher.size() == 0) return;
        List<String> tail = words.subList(Math.max(0, words.size() - 6), words.size());
        int ni = matcher.match(tail, wordIdx);
        if (ni < 0 || ni == wordIdx) return;
        wordIdx = ni;
        pv.setReadUpTo(matcher.ends[wordIdx - 1]);
        targetScroll = wordIdx < matcher.size() ? pv.scrollForChar(matcher.starts[wordIdx]) : pv.getMaxScroll();
        if (wordIdx >= matcher.size()) flash("Fim do roteiro");
    }

    @Override
    public void onVoiceStatus(String status, boolean ok) {
        voiceStatus = status;
        updateInfo();
    }

    // ------------------------------------------------------------------ toque

    @Override
    public void onTap() {
        if (panel.getVisibility() == View.VISIBLE) {
            panel.setVisibility(View.GONE);
            return;
        }
        if (controlsVisible) hideControls();
        else showControls();
    }

    @Override
    public void onUserScrolled() {
        syncAfterManualMove();
    }

    @Override
    public void onLayoutChanged() {
        recomputeSpeed();
        if (s != null && s.voice && matcher.size() > 0) {
            targetScroll = wordIdx < matcher.size() ? pv.scrollForChar(matcher.starts[wordIdx]) : pv.getMaxScroll();
        }
    }

    // ------------------------------------------------------------------ controle externo (teclas)

    private int mapKey(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_SPACE:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_HEADSETHOOK:
            case KeyEvent.KEYCODE_B:
            case KeyEvent.KEYCODE_PERIOD:
            case KeyEvent.KEYCODE_F5:
            case KeyEvent.KEYCODE_BUTTON_A:
                return A_PLAY;
            case KeyEvent.KEYCODE_PAGE_DOWN:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                return A_FWD;
            case KeyEvent.KEYCODE_PAGE_UP:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                return A_BACK;
            case KeyEvent.KEYCODE_VOLUME_UP:
                return s.volumeKeys == 1 ? A_BACK : s.volumeKeys == 2 ? A_PLAY : A_NONE;
            case KeyEvent.KEYCODE_VOLUME_DOWN:
                return s.volumeKeys == 1 ? A_FWD : s.volumeKeys == 2 ? A_PLAY : A_NONE;
            case KeyEvent.KEYCODE_N:
                return A_NEXT;
            case KeyEvent.KEYCODE_P:
                return A_PREV;
            case KeyEvent.KEYCODE_PLUS:
            case KeyEvent.KEYCODE_EQUALS:
            case KeyEvent.KEYCODE_NUMPAD_ADD:
                return A_FASTER;
            case KeyEvent.KEYCODE_MINUS:
            case KeyEvent.KEYCODE_NUMPAD_SUBTRACT:
                return A_SLOWER;
            case KeyEvent.KEYCODE_MOVE_HOME:
            case KeyEvent.KEYCODE_H:
                return A_TOP;
            case KeyEvent.KEYCODE_V:
                return A_VOICE;
            case KeyEvent.KEYCODE_M:
                return A_MIRROR;
            default:
                return A_NONE;
        }
    }

    private static boolean hasLongPress(int a) {
        return a == A_FWD || a == A_BACK || a == A_PLAY;
    }

    private final Runnable longPress = () -> {
        longFired = true;
        switch (keyAction) {
            case A_FWD:
                loadScript(index + 1);
                break;
            case A_BACK:
                loadScript(index - 1);
                break;
            case A_PLAY:
                pause();
                goTop();
                break;
            default:
                break;
        }
    };

    private void perform(int a) {
        switch (a) {
            case A_PLAY:
                togglePlay();
                break;
            case A_FWD:
                step(1);
                break;
            case A_BACK:
                step(-1);
                break;
            case A_NEXT:
                loadScript(index + 1);
                break;
            case A_PREV:
                loadScript(index - 1);
                break;
            case A_FASTER:
                changeSpeed(1);
                break;
            case A_SLOWER:
                changeSpeed(-1);
                break;
            case A_TOP:
                goTop();
                break;
            case A_VOICE:
                toggleVoice();
                break;
            case A_MIRROR:
                s.mirrorH = !s.mirrorH;
                applySettings(false);
                break;
            default:
                break;
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) return super.dispatchKeyEvent(e);
        boolean panelOpen = panel != null && panel.getVisibility() == View.VISIBLE;
        // atalhos 1–9 abrem o roteiro correspondente
        if (!panelOpen && code >= KeyEvent.KEYCODE_1 && code <= KeyEvent.KEYCODE_9) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                int i = code - KeyEvent.KEYCODE_1;
                if (i < scripts.size()) loadScript(i);
            }
            return true;
        }
        int action = mapKey(code);
        if (action == A_NONE) return super.dispatchKeyEvent(e);
        boolean nav = code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN
                || code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
                || code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                || code == KeyEvent.KEYCODE_SPACE;
        if (panelOpen && nav) return super.dispatchKeyEvent(e);

        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getRepeatCount() == 0) {
                h.removeCallbacks(longPress);
                longFired = false;
                if (hasLongPress(action)) {
                    keyAction = action;
                    h.postDelayed(longPress, 650);
                } else {
                    keyAction = A_NONE;
                    perform(action);
                }
            }
            return true;
        }
        if (e.getAction() == KeyEvent.ACTION_UP) {
            if (keyAction == action) {
                h.removeCallbacks(longPress);
                if (!longFired) perform(action);
                keyAction = A_NONE;
            }
            return true;
        }
        return true;
    }

    // ------------------------------------------------------------------ controle remoto (Wi-Fi)

    private void startServerIfEnabled() {
        if (!s.remote) {
            remoteUrl = null;
            updateInfo();
            return;
        }
        if (server == null) {
            String html;
            try (InputStream in = getAssets().open("remote.html")) {
                html = new String(Store.readAll(in), StandardCharsets.UTF_8);
            } catch (Exception e) {
                html = "<h1>Erro ao carregar o controle</h1>";
            }
            server = new RemoteServer(this, s.pin, html);
        }
        int port = server.start();
        String ip = RemoteServer.localIp();
        remoteUrl = (port > 0 && ip != null) ? "http://" + ip + ":" + port + "/" + s.pin : null;
        updateInfo();
    }

    private void stopServer() {
        if (server != null) server.stop();
        server = null;
    }

    private void showRemoteHelp() {
        startServerIfEnabled();
        String url = remoteUrl != null ? remoteUrl
                : (s.remote ? "(sem rede — conecte os dois celulares no mesmo Wi-Fi ou no roteador deste celular)"
                : "(desligado nos ajustes)");
        String msg = "CONTROLE PELO CELULAR\n"
                + "Conecte o outro celular na mesma rede Wi-Fi (ou no roteador/ponto de acesso deste celular) e abra no navegador:\n\n"
                + url + "\n\n"
                + "CONTROLE BLUETOOTH\n"
                + "Pareie nas configurações de Bluetooth do Android e use:\n"
                + "• Passador de slides: ▶/◀ ou PageUp/PageDown → avança / volta\n"
                + "• Botão de selfie (Vol+): volta ou play/pausa (escolha nos ajustes)\n"
                + "• Espaço, Enter ou ▶❚❚ de mídia → play / pausa\n"
                + "• Segurar avançar/voltar → próximo / roteiro anterior\n"
                + "• Segurar play → volta ao início\n"
                + "• Teclado: N/P troca roteiro, 1–9 abre roteiro, +/− velocidade, V voz, M espelho, H início";
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Controle externo")
                .setMessage(msg)
                .setPositiveButton("OK", null)
                .show();
    }

    private String onUi(Callable<String> c) {
        FutureTask<String> t = new FutureTask<>(c);
        h.post(t);
        try {
            return t.get(3, TimeUnit.SECONDS);
        } catch (Exception e) {
            return "{}";
        }
    }

    private String buildStatus() {
        try {
            JSONObject o = new JSONObject();
            Script sc = scripts.isEmpty() ? null : scripts.get(index);
            o.put("title", sc == null ? "" : sc.displayTitle());
            o.put("index", index);
            o.put("count", scripts.size());
            o.put("playing", playing);
            o.put("voice", s.voice);
            o.put("speed", s.speedLabel());
            float max = pv.getMaxScroll();
            o.put("progress", max > 0 ? pv.getScroll() / max : 0);
            o.put("elapsed", Settings.fmtTime((int) elapsedSec));
            o.put("total", Settings.fmtTime(Math.round(s.secondsFor(matcher.size()))));
            o.put("size", s.textSizeSp);
            o.put("mirror", s.mirrorH);
            JSONArray titles = new JSONArray();
            for (Script x : scripts) titles.put(x.displayTitle());
            o.put("scripts", titles);
            return o.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    @Override
    public String statusJson() {
        return onUi(this::buildStatus);
    }

    @Override
    public String command(final String a, final String v) {
        return onUi(() -> {
            if (a != null) {
                switch (a) {
                    case "play": togglePlay(); break;
                    case "back": step(-1); break;
                    case "fwd": step(1); break;
                    case "top": goTop(); break;
                    case "next": loadScript(index + 1); break;
                    case "prev": loadScript(index - 1); break;
                    case "faster": changeSpeed(1); break;
                    case "slower": changeSpeed(-1); break;
                    case "voice": toggleVoice(); break;
                    case "bigger": changeFont(4); break;
                    case "smaller": changeFont(-4); break;
                    case "mirror": s.mirrorH = !s.mirrorH; applySettings(false); break;
                    case "open":
                        try {
                            loadScript(Integer.parseInt(v));
                        } catch (Exception ignored) {
                        }
                        break;
                    default: break;
                }
            }
            return buildStatus();
        });
    }

    @Override
    public String addScript(final String title, final String text) {
        return onUi(() -> {
            if (text == null || text.trim().isEmpty()) return "{\"ok\":false}";
            scripts = Store.load(this);
            Script sc = new Script(System.currentTimeMillis(), title == null ? "" : title.trim(), text);
            scripts.add(sc);
            Store.save(this, scripts);
            loadScript(scripts.size() - 1);
            return buildStatus();
        });
    }

    // ------------------------------------------------------------------ painel de ajustes

    private interface IntSetter {
        void set(int v);
    }

    private interface Fmt {
        String f(int v);
    }

    private interface BoolSetter {
        void set(boolean v);
    }

    private LinearLayout box;
    private View wpmRow, durRow;

    private void showPanel() {
        buildPanel();
        panel.setVisibility(View.VISIBLE);
        h.removeCallbacks(autoHide);
    }

    private void buildPanel() {
        panel.removeAllViews();
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 16);
        box.setPadding(p, p, p, p * 2);
        panel.addView(box);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(this, "Ajustes", 22, Ui.TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button close = Ui.button(this, "Fechar", Ui.CARD2);
        close.setOnClickListener(v -> panel.setVisibility(View.GONE));
        head.addView(close);
        box.addView(head);

        section("Texto");
        spinner("Fonte", Settings.FONT_NAMES, s.font, v -> {
            s.font = v;
            applySettings(true);
        });
        toggle("Negrito", s.bold, v -> {
            s.bold = v;
            applySettings(true);
        });
        seek("Tamanho da fonte", 16, 160, 2, s.textSizeSp, v -> v + "", v -> {
            s.textSizeSp = v;
            applySettings(true);
        });
        seek("Espaço entre linhas", 100, 250, 5, s.lineSpacingPct, v -> v + "%", v -> {
            s.lineSpacingPct = v;
            applySettings(true);
        });
        seek("Margens laterais", 0, 30, 1, s.marginPct, v -> v + "%", v -> {
            s.marginPct = v;
            applySettings(true);
        });
        toggle("Centralizar texto", s.center, v -> {
            s.center = v;
            applySettings(true);
        });
        spinner("Cores", Settings.COLOR_NAMES, s.colorPreset, v -> {
            s.colorPreset = v;
            applySettings(true);
        });
        toggle("Apagar o texto já lido", s.dimRead, v -> {
            s.dimRead = v;
            applySettings(true);
            syncAfterManualMove();
        });

        section("Velocidade e tempo");
        spinner("Controlar por", Settings.MODE_NAMES, s.mode, v -> {
            s.mode = v;
            wpmRow.setVisibility(v == 0 ? View.VISIBLE : View.GONE);
            durRow.setVisibility(v == 1 ? View.VISIBLE : View.GONE);
            applySettings(false);
        });
        wpmRow = seek("Velocidade", 40, 320, 5, s.wpm, v -> v + " palavras/min  (~" + Settings.fmtTime(Math.round(matcher.size() * 60f / v)) + ")", v -> {
            s.wpm = v;
            applySettings(false);
        });
        durRow = seek("Duração do vídeo", 10, 1800, 5, s.durationSec, Settings::fmtTime, v -> {
            s.durationSec = v;
            applySettings(false);
        });
        wpmRow.setVisibility(s.mode == 0 ? View.VISIBLE : View.GONE);
        durRow.setVisibility(s.mode == 1 ? View.VISIBLE : View.GONE);
        spinner("Contagem regressiva", Settings.COUNTDOWN_NAMES, s.countdownIdx, v -> {
            s.countdownIdx = v;
            applySettings(false);
        });

        section("Espelhamento");
        toggle("Espelhar na horizontal (vidro/beam splitter)", s.mirrorH, v -> {
            s.mirrorH = v;
            applySettings(false);
        });
        toggle("Espelhar na vertical", s.mirrorV, v -> {
            s.mirrorV = v;
            applySettings(false);
        });

        section("Guia de olhar");
        toggle("Mostrar guia (setas + faixa)", s.eyeLine, v -> {
            s.eyeLine = v;
            applySettings(true);
        });
        seek("Posição da guia (do topo)", 10, 70, 1, s.eyeLinePct, v -> v + "%", v -> {
            s.eyeLinePct = v;
            applySettings(true);
        });

        section("Modo voz");
        TextView vh = Ui.text(this, "O texto avança conforme você lê em voz alta. Usa o reconhecimento de voz do Google; "
                + "para funcionar sem internet, baixe o idioma em Configurações › Google › Reconhecimento de voz offline.", 13, Ui.MUTED);
        box.addView(vh);
        toggle("Seguir minha voz", s.voice, v -> {
            if (v != s.voice) toggleVoice();
        });
        spinner("Idioma", Settings.LANG_NAMES, s.langIdx, v -> {
            s.langIdx = v;
            applySettings(false);
            if (playing && s.voice) {
                stopVoice();
                h.postDelayed(this::startVoice, 700);
            }
        });
        toggle("Silenciar bipes do microfone", s.muteBeeps, v -> {
            s.muteBeeps = v;
            applySettings(false);
        });

        section("Controle externo");
        spinner("Teclas de volume / botão de selfie", Settings.VOLUME_NAMES, s.volumeKeys, v -> {
            s.volumeKeys = v;
            applySettings(false);
        });
        toggle("Controle por outro celular (Wi-Fi)", s.remote, v -> {
            s.remote = v;
            applySettings(false);
            if (v) startServerIfEnabled();
            else {
                stopServer();
                remoteUrl = null;
                updateInfo();
            }
        });
        Button help = Ui.button(this, "Ver endereço e atalhos do controle", Ui.CARD2);
        help.setOnClickListener(v -> showRemoteHelp());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 8);
        box.addView(help, lp);
    }

    private void section(String t) {
        TextView tv = Ui.text(this, t.toUpperCase(), 12, Ui.ACCENT);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 22);
        lp.bottomMargin = Ui.dp(this, 4);
        box.addView(tv, lp);
    }

    private View seek(String label, final int min, int max, final int step, int value, final Fmt fmt, final IntSetter setter) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
        final TextView tv = Ui.text(this, label + ": " + fmt.f(value), 15, Ui.TEXT);
        row.addView(tv);
        SeekBar sb = new SeekBar(this);
        sb.setMax((max - min) / step);
        sb.setProgress(Settings.clamp((value - min) / step, 0, (max - min) / step));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                int v = min + progress * step;
                tv.setText(label + ": " + fmt.f(v));
                setter.set(v);
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
            }
        });
        row.addView(sb, new LinearLayout.LayoutParams(-1, Ui.dp(this, 36)));
        box.addView(row);
        return row;
    }

    private void toggle(String label, boolean value, final BoolSetter setter) {
        Switch sw = new Switch(this);
        sw.setText(label);
        sw.setTextColor(Ui.TEXT);
        sw.setTextSize(15);
        sw.setChecked(value);
        sw.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        sw.setOnCheckedChangeListener((b, v) -> setter.set(v));
        box.addView(sw, new LinearLayout.LayoutParams(-1, -2));
    }

    private void spinner(String label, String[] items, final int value, final IntSetter setter) {
        TextView tv = Ui.text(this, label, 15, Ui.TEXT);
        tv.setPadding(0, Ui.dp(this, 10), 0, 0);
        box.addView(tv);
        Spinner sp = new Spinner(this);
        ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sp.setAdapter(ad);
        sp.setSelection(value, false);
        sp.setBackground(Ui.round(Ui.CARD2, Ui.dp(this, 10)));
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            int current = value;

            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position == current) return;
                current = position;
                setter.set(position);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 46));
        lp.topMargin = Ui.dp(this, 4);
        box.addView(sp, lp);
    }
}
