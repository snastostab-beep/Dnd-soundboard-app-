package com.dndsoundboard.app;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.webkit.WebView;

import androidx.documentfile.provider.DocumentFile;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Plays every sound with Android's own MediaPlayer, one player per sound, so many sounds can play together
 * and keep playing when the screen is off. Lives for the whole app process, not just the window.
 */
public final class SoundEngine {
    private static final Pattern AUDIO = Pattern.compile(".*\\.(mp3|wav|ogg|m4a|flac|aac|opus|webm)$", Pattern.CASE_INSENSITIVE);
    private static final Handler main = new Handler(Looper.getMainLooper());

    private static Context ctx;
    private static SharedPreferences prefs;
    private static WeakReference<WebView> web = new WeakReference<>(null);
    private static final Map<String, Uri> files = new HashMap<>();      // relative path -> file
    private static final Map<String, Track> tracks = new HashMap<>();   // sound id -> player

    private static final class Track {
        String id, rel;
        MediaPlayer mp;
        boolean prepared, want, loop;
        float vol = 1f;
        int pendingSeek = -1;
    }

    private SoundEngine() { }

    static synchronized void init(Context c) {
        if (ctx != null) return;
        ctx = c;
        prefs = c.getSharedPreferences("soundboard", Context.MODE_PRIVATE);
    }

    static void attach(WebView w) { web = new WeakReference<>(w); }
    static void detach(WebView w) { if (web.get() == w) web = new WeakReference<>(null); }

    // ---------- Sound folder ----------
    static void setFolder(Uri tree) { prefs.edit().putString("folder", tree.toString()).apply(); }

    private static DocumentFile root() {
        String s = prefs.getString("folder", null);
        if (s == null) return null;
        DocumentFile d = DocumentFile.fromTreeUri(ctx, Uri.parse(s));
        return (d != null && d.canRead()) ? d : null;
    }

    static String folderName() {
        DocumentFile r = root();
        return r == null ? "" : String.valueOf(r.getName());
    }

    static String scan() {
        JSONArray out = new JSONArray();
        Map<String, Uri> found = new HashMap<>();
        DocumentFile r = root();
        if (r != null) walk(r, "", "", 0, out, found);
        synchronized (files) { files.clear(); files.putAll(found); }
        return out.toString();
    }

    private static void walk(DocumentFile dir, String prefix, String top, int depth,
                             JSONArray out, Map<String, Uri> found) {
        List<DocumentFile> kids = new ArrayList<>();
        for (DocumentFile f : dir.listFiles()) kids.add(f);
        kids.sort((a, b) -> String.valueOf(a.getName()).compareToIgnoreCase(String.valueOf(b.getName())));
        for (DocumentFile f : kids) {
            String name = String.valueOf(f.getName());
            if (name.startsWith(".")) continue;
            if (f.isDirectory()) {
                if (depth < 4) walk(f, prefix + name + "/", top.isEmpty() ? name : top, depth + 1, out, found);
            } else if (AUDIO.matcher(name).matches()) {
                String rel = prefix + name;
                found.put(rel, f.getUri());
                try {
                    JSONObject o = new JSONObject();
                    o.put("rel", rel);
                    o.put("name", name.replaceAll("\\.[^.]+$", ""));
                    o.put("dir", top);
                    out.put(o);
                } catch (Exception ignored) { }
            }
        }
    }

    // ---------- Players ----------
    /** Registers a sound and returns its current state (so a reopened window shows what is still playing). */
    static String load(String id, String rel) {
        synchronized (tracks) {
            Track t = tracks.get(id);
            if (t == null) {
                t = new Track();
                t.id = id;
                tracks.put(id, t);
            }
            t.rel = rel;
            return stateOf(t).toString();
        }
    }

    private static Track track(String id) { synchronized (tracks) { return tracks.get(id); } }

    static void play(String id) {
        main.post(() -> {
            Track t = track(id);
            if (t == null) return;
            t.want = true;
            if (t.mp == null) create(t);
            else if (t.prepared && !t.mp.isPlaying()) t.mp.start();
            updateService();
        });
    }

    private static void create(Track t) {
        Uri u;
        synchronized (files) { u = files.get(t.rel); }
        if (u == null) { t.want = false; emit(t.id, "error"); return; }
        MediaPlayer mp = new MediaPlayer();
        t.mp = mp;
        t.prepared = false;
        try {
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            mp.setDataSource(ctx, u);
            mp.setLooping(t.loop);
            mp.setVolume(t.vol, t.vol);
            mp.setOnPreparedListener(p -> {
                t.prepared = true;
                if (t.pendingSeek >= 0) { p.seekTo(t.pendingSeek); t.pendingSeek = -1; }
                if (t.want) p.start();
            });
            mp.setOnCompletionListener(p -> {
                if (t.loop) return;
                t.want = false;
                emit(t.id, "ended");
                updateService();
            });
            mp.setOnErrorListener((p, what, extra) -> {
                t.want = false;
                releasePlayer(t);
                emit(t.id, "error");
                updateService();
                return true;
            });
            mp.prepareAsync();
        } catch (Exception e) {
            t.want = false;
            releasePlayer(t);
            emit(t.id, "error");
        }
    }

    static void pause(String id) {
        main.post(() -> {
            Track t = track(id);
            if (t == null) return;
            t.want = false;
            if (t.mp != null && t.prepared && t.mp.isPlaying()) t.mp.pause();
            updateService();
        });
    }

    static void seek(String id, int ms) {
        main.post(() -> {
            Track t = track(id);
            if (t == null) return;
            if (t.mp != null && t.prepared) t.mp.seekTo(ms);
            else t.pendingSeek = ms;
        });
    }

    static void setVolume(String id, float v) {
        main.post(() -> {
            Track t = track(id);
            if (t == null) return;
            t.vol = Math.max(0f, Math.min(1f, v));
            if (t.mp != null) t.mp.setVolume(t.vol, t.vol);
        });
    }

    static void setLoop(String id, boolean loop) {
        main.post(() -> {
            Track t = track(id);
            if (t == null) return;
            t.loop = loop;
            if (t.mp != null) t.mp.setLooping(loop);
        });
    }

    static void release(String id) {
        main.post(() -> {
            Track t;
            synchronized (tracks) { t = tracks.remove(id); }
            if (t != null) releasePlayer(t);
            updateService();
        });
    }

    /** Used by the notification's "Stop all" button. */
    static void stopAll() {
        main.post(() -> {
            List<Track> all;
            synchronized (tracks) { all = new ArrayList<>(tracks.values()); }
            for (Track t : all) {
                if (!t.want && (t.mp == null || !t.prepared || !t.mp.isPlaying())) continue;
                t.want = false;
                if (t.mp != null && t.prepared) { t.mp.pause(); t.mp.seekTo(0); }
                emit(t.id, "stopped");
            }
            updateService();
        });
    }

    private static void releasePlayer(Track t) {
        if (t.mp != null) {
            try { t.mp.release(); } catch (Exception ignored) { }
        }
        t.mp = null;
        t.prepared = false;
    }

    static String states() {
        JSONObject all = new JSONObject();
        synchronized (tracks) {
            for (Track t : tracks.values()) {
                if (t.mp == null) continue;
                try { all.put(t.id, stateOf(t)); } catch (Exception ignored) { }
            }
        }
        return all.toString();
    }

    private static JSONObject stateOf(Track t) {
        JSONObject o = new JSONObject();
        try {
            int pos = 0, dur = 0;
            if (t.mp != null && t.prepared) {
                try { pos = t.mp.getCurrentPosition(); dur = t.mp.getDuration(); } catch (Exception ignored) { }
            }
            o.put("pos", pos);
            o.put("dur", dur);
            o.put("playing", t.want);
        } catch (Exception ignored) { }
        return o;
    }

    // ---------- Background playback ----------
    private static boolean anyPlaying() {
        synchronized (tracks) {
            for (Track t : tracks.values()) if (t.want) return true;
        }
        return false;
    }

    private static boolean serviceOn = false;

    private static void updateService() {
        boolean on = anyPlaying();
        if (on == serviceOn) return;
        serviceOn = on;
        Intent i = new Intent(ctx, PlaybackService.class);
        try {
            if (on) ctx.startForegroundService(i);
            else ctx.stopService(i);
        } catch (Exception ignored) { }
    }

    // ---------- Tell the screen about changes ----------
    private static void emit(String id, String type) {
        main.post(() -> {
            WebView w = web.get();
            if (w == null) return;
            w.evaluateJavascript("window.__nativeEvent && window.__nativeEvent("
                    + JSONObject.quote(id) + "," + JSONObject.quote(type) + ")", null);
        });
    }
}
