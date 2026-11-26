package dev.verify.asr;

import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.view.inputmethod.InputConnection;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import dev.tinyasr.app.TinyAsr;

/**
 * Google-IME-style dictation keyboard (offline).
 *
 * Hold the mic button to talk. Words appear live in the focused text field as
 * composing text (underlined) while you speak, and committed words are inserted
 * permanently as they stabilize. Release to finish.
 *
 * The engine is loaded lazily on a background thread (never on the input-view
 * thread), so the IME always registers and appears in the keyboard list even if
 * a model is missing or a native load fails.
 */
public class DictationIme extends InputMethodService {

    private static final int RATE = 16000;
    private static final int CHUNK = 1600; // 100 ms

    private Button micBtn;
    private boolean speaking = false;
    private long models = 0;
    private long lastSession = 0;
    private boolean engineReady = false;
    private final List<String> langs = new ArrayList<>();
    private File vadFile;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    public View onCreateInputView() {
        View v = getLayoutInflater().inflate(R.layout.ime_keyboard, null);
        micBtn = v.findViewById(R.id.micBtn);
        micBtn.setOnTouchListener((view, event) -> {
            if (!engineReady) return false;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startSpeaking();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    stopSpeakingAndFinish();
                    return true;
            }
            return false;
        });
        loadEngineInBackground();
        return v;
    }

    /** Load model + VAD on a background thread so the IME never blocks/crashes. */
    private void loadEngineInBackground() {
        micBtn.setText("loading model…");
        vadFile = new File(getCacheDir(), "silero_vad.onnx");
        copyAssetTo("silero_vad.onnx", vadFile);
        File model = new File(getCacheDir(), "model.tzf");
        if (!model.exists()) {
            micBtn.setText(getString(R.string.ime_dictate) + "\n(open the app, pick a .tzf model, then reopen keyboard)");
            return;
        }
        new Thread(() -> {
            long h = 0;
            try {
                h = TinyAsr.nativeLoadPaths(model.getAbsolutePath(), vadFile.getAbsolutePath(), 0);
            } catch (Throwable t) {
                h = 0;
            }
            final long handle = h;
            ui.post(() -> {
                if (handle == 0) {
                    micBtn.setText(getString(R.string.ime_dictate) + "\n(model failed to load)");
                    return;
                }
                models = handle;
                langs.clear();
                int n = 0;
                try { n = TinyAsr.nativeLangCount(handle); } catch (Throwable ignored) {}
                for (int i = 0; i < n; i++) {
                    try { langs.add(TinyAsr.nativeLang(handle, i)); } catch (Throwable ignored) {}
                }
                engineReady = true;
                micBtn.setText(getString(R.string.ime_dictate));
            });
        }).start();
    }

    private String autoLangs() {
        StringBuilder sb = new StringBuilder();
        for (String l : langs) { if (sb.length() > 0) sb.append(','); sb.append(l); }
        return sb.toString();
    }

    private long createSession() {
        return TinyAsr.nativeSessionNew(models, autoLangs(), null, 0);
    }

    // ------------------------------------------------------------------ hold --

    private void startSpeaking() {
        if (models == 0 || speaking) return;
        speaking = true;
        micBtn.setText("… speaking — release to stop …");
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.setComposingText("", 1); // clear any stale composing

        final long session = createSession();
        if (session == 0) { speaking = false; micBtn.setText(getString(R.string.ime_dictate)); return; }

        final int minBuf = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        Thread t = new Thread(() -> {
            AudioRecord rec = new AudioRecord(MediaRecorder.AudioSource.MIC, RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(minBuf, 8192));
            try {
                rec.startRecording();
                short[] buf = new short[CHUNK];
                while (speaking && session != 0) {
                    int r = rec.read(buf, 0, CHUNK);
                    if (r <= 0) continue;
                    float[] f = new float[r];
                    for (int i = 0; i < r; i++) f[i] = buf[i] / 32768f;
                    String json = TinyAsr.nativeSessionPush(session, f, r);
                    if (json != null) applyEvents(json, session);
                }
            } catch (Throwable ignored) {
            } finally {
                try { rec.stop(); } catch (Exception ignored) {}
                rec.release();
            }
        });
        t.start();
    }

    private void stopSpeakingAndFinish() {
        if (!speaking) return;
        speaking = false;
        final long session = lastSession;
        if (session != 0) {
            new Thread(() -> {
                try {
                    String fin = TinyAsr.nativeSessionFinish(session);
                    if (fin != null) applyEvents(fin, session);
                    TinyAsr.nativeSessionFree(session);
                } catch (Throwable ignored) {
                }
                ui.post(() -> micBtn.setText(getString(R.string.ime_dictate)));
            }).start();
        } else {
            micBtn.setText(getString(R.string.ime_dictate));
        }
        lastSession = 0;
    }

    /** Parse events and update the input connection on the UI thread. */
    private void applyEvents(final String json, long session) {
        lastSession = session;
        try {
            final StringBuilder committed = new StringBuilder();
            final StringBuilder[] part = {new StringBuilder()};
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String type = o.optString("type");
                if ("commit".equals(type)) {
                    JSONArray words = o.optJSONArray("words");
                    if (words != null) {
                        for (int k = 0; k < words.length(); k++) {
                            JSONObject w = words.optJSONObject(k);
                            if (w == null) continue;
                            String t = w.optString("text");
                            if (t.isEmpty()) continue;
                            if (committed.length() > 0) committed.append(' ');
                            committed.append(t);
                        }
                    }
                } else if ("partial".equals(type)) {
                    part[0].setLength(0);
                    JSONArray open = o.optJSONArray("open");
                    if (open != null) {
                        for (int k = 0; k < open.length(); k++) {
                            JSONObject w = open.optJSONObject(k);
                            if (w != null && part[0].length() > 0) part[0].append(' ');
                            if (w != null) part[0].append(w.optString("text"));
                        }
                    }
                }
            }
            final String commitText = committed.toString();
            final String partialText = part[0].toString();
            ui.post(() -> {
                InputConnection ic = getCurrentInputConnection();
                if (ic == null) return;
                if (!commitText.isEmpty()) {
                    ic.setComposingText("", 1);
                    ic.commitText(commitText, 1);
                } else if (!partialText.isEmpty()) {
                    ic.setComposingText(partialText, 1);
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private void copyAssetTo(String asset, File dst) {
        try (InputStream in = getAssets().open(asset);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] b = new byte[1 << 16];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
        } catch (Throwable ignored) { }
    }

    @Override
    public void onDestroy() {
        speaking = false;
        if (models != 0) {
            try { TinyAsr.nativeFree(models); } catch (Throwable ignored) {}
        }
        models = 0;
        super.onDestroy();
    }
}
