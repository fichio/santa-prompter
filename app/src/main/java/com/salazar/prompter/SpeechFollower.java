package com.salazar.prompter;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;
import java.util.List;

/**
 * Escuta o apresentador continuamente (reinicia o reconhecedor sempre que ele para)
 * e entrega as palavras ouvidas para o teleprompter.
 */
final class SpeechFollower implements RecognitionListener {

    interface Listener {
        void onHeard(List<String> words);

        void onVoiceStatus(String status, boolean ok);
    }

    private static final int[] MUTE_STREAMS = {AudioManager.STREAM_MUSIC, AudioManager.STREAM_SYSTEM, AudioManager.STREAM_NOTIFICATION};

    private final Context ctx;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SpeechRecognizer recognizer;
    private Intent intent;
    private boolean running;
    private boolean muted;
    private boolean muteBeeps;
    private int errorsInRow;

    SpeechFollower(Context ctx, Listener listener) {
        this.ctx = ctx.getApplicationContext();
        this.listener = listener;
    }

    boolean isRunning() {
        return running;
    }

    static boolean available(Context c) {
        return SpeechRecognizer.isRecognitionAvailable(c);
    }

    void start(String lang, boolean muteBeeps) {
        if (running) return;
        if (!available(ctx)) {
            listener.onVoiceStatus("Reconhecimento de voz indisponível neste aparelho (instale/ative o app Google)", false);
            return;
        }
        this.muteBeeps = muteBeeps;
        running = true;
        errorsInRow = 0;
        intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang);
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.getPackageName());
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 6000);
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 6000);
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 20000);
        if (muteBeeps) mute(true);
        createAndListen();
        listener.onVoiceStatus("Ouvindo…", true);
    }

    void stop() {
        running = false;
        handler.removeCallbacksAndMessages(null);
        destroyRecognizer();
        // espera o "bip" de encerramento passar antes de devolver o som
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!running) mute(false);
            }
        }, 600);
    }

    private void createAndListen() {
        destroyRecognizer();
        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(ctx);
            recognizer.setRecognitionListener(this);
            recognizer.startListening(intent);
        } catch (Exception e) {
            scheduleRestart(500);
        }
    }

    private void destroyRecognizer() {
        if (recognizer != null) {
            try {
                recognizer.cancel();
                recognizer.destroy();
            } catch (Exception ignored) {
            }
            recognizer = null;
        }
    }

    private void listenAgain() {
        if (!running) return;
        if (recognizer == null) {
            createAndListen();
            return;
        }
        try {
            recognizer.startListening(intent);
        } catch (Exception e) {
            createAndListen();
        }
    }

    private void scheduleRestart(long delay) {
        if (!running) return;
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                listenAgain();
            }
        }, delay);
    }

    private void mute(boolean m) {
        if (m == muted) return;
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        for (int s : MUTE_STREAMS) {
            try {
                am.adjustStreamVolume(s, m ? AudioManager.ADJUST_MUTE : AudioManager.ADJUST_UNMUTE, 0);
            } catch (Exception ignored) {
            }
        }
        muted = m;
    }

    private void deliver(Bundle b) {
        if (b == null) return;
        ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (r == null || r.isEmpty()) return;
        List<String> words = TextMatcher.tokenize(r.get(0));
        if (!words.isEmpty()) listener.onHeard(words);
    }

    @Override
    public void onReadyForSpeech(Bundle params) {
        errorsInRow = 0;
        listener.onVoiceStatus("Ouvindo…", true);
    }

    @Override
    public void onBeginningOfSpeech() {
    }

    @Override
    public void onRmsChanged(float rmsdB) {
    }

    @Override
    public void onBufferReceived(byte[] buffer) {
    }

    @Override
    public void onEndOfSpeech() {
    }

    @Override
    public void onError(int error) {
        if (!running) return;
        switch (error) {
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                listener.onVoiceStatus("Sem permissão de microfone", false);
                stop();
                return;
            case SpeechRecognizer.ERROR_NO_MATCH:
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                scheduleRestart(50);
                return;
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                destroyRecognizer();
                scheduleRestart(400);
                return;
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
            case SpeechRecognizer.ERROR_SERVER:
                listener.onVoiceStatus("Sem internet para o reconhecimento — baixe o idioma offline no Google", false);
                break;
            default:
                break;
        }
        errorsInRow++;
        destroyRecognizer();
        scheduleRestart(Math.min(3000, 250L * errorsInRow));
    }

    @Override
    public void onResults(Bundle results) {
        deliver(results);
        scheduleRestart(30);
    }

    @Override
    public void onPartialResults(Bundle partialResults) {
        deliver(partialResults);
    }

    @Override
    public void onEvent(int eventType, Bundle params) {
    }
}
