package app.englishkids;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.webkit.*;
import org.json.*;

import java.io.*;
import java.util.*;
import java.util.zip.*;

public class MainActivity extends Activity {
    private static final String HOST = "englishkids.invalid";
    private static final int PICK = 1;
    private WebView web;
    private TextToSpeech tts;
    private volatile boolean ttsReady;
    private long updateId = -1;
    private BroadcastReceiver updRx;
    private static final String REPO_URL = "https://github.com/borizzzru-dot/english-kids-app/";

    private static final class Pack {
        String id, name;
        File file;
        Map<String, String> clips;
    }

    private final Map<String, Pack> voices = new HashMap<String, Pack>(); // скачанные русские голоса
    private static final String VOICE_BASE = "https://raw.githubusercontent.com/borizzzru-dot/english-kids-app/";
    private final List<Pack> packs = new ArrayList<Pack>(); // новые первыми
    private final Map<String, byte[]> enClips = new HashMap<String, byte[]>();
    private final Map<String, byte[]> ruClips = new HashMap<String, byte[]>();
    private boolean builtinLoaded;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        loadUserPacks();
        loadVoices();
        tts = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
            public void onInit(int status) {
                if (status != TextToSpeech.SUCCESS) return;
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { }
                    @Override public void onDone(String id) { js("window.__tts&&__tts(" + JSONObject.quote(id) + ")"); }
                    @Override public void onError(String id) { onDone(id); }
                });
                ttsReady = true;
            }
        });
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        web.addJavascriptInterface(new Bridge(), "AndroidApp");
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return serve(r.getUrl()); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !HOST.equals(r.getUrl().getHost()); }
        });
        setContentView(web);
        web.loadUrl("https://" + HOST + "/index.html");
    }

    private void updMsg(String m) { js("window.__upd&&__upd(" + JSONObject.quote(m) + ")"); }

    // скачивание обновления системным загрузчиком и запуск установки
    private void startUpdate(String url) {
        try {
            File dir = getExternalFilesDir(null);
            File[] old = dir == null ? null : dir.listFiles();
            if (old != null) for (File f : old) if (f.getName().startsWith("update-")) f.delete();
            DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            DownloadManager.Request rq = new DownloadManager.Request(Uri.parse(url));
            rq.setTitle("English Kids — обновление");
            rq.setDescription("Загрузка новой версии");
            rq.setMimeType("application/vnd.android.package-archive");
            rq.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            rq.setDestinationInExternalFilesDir(this, null, "update-" + System.currentTimeMillis() + ".apk");
            updateId = dm.enqueue(rq);
            if (updRx == null) {
                updRx = new BroadcastReceiver() {
                    @Override public void onReceive(Context c, Intent i) {
                        if (i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) == updateId) installUpdate();
                    }
                };
                registerReceiver(updRx, new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE));
            }
            updMsg("Скачиваю обновление… Ход загрузки виден в уведомлениях. Когда файл скачается, откроется список загрузок — нажмите на файл, чтобы установить.");
        } catch (Exception e) {
            updMsg("fail");
        }
    }

    // без права установки пакетов: показываем скачанный файл в «Загрузках», установку подтверждает система
    private void installUpdate() {
        try {
            Intent i = new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) { /* уведомление о загрузке тоже открывает файл */ }
        updMsg("Обновление скачано. Нажмите на файл EnglishKids.apk в открывшемся списке загрузок (или на уведомление о загрузке) и подтвердите установку.");
    }

    private void js(final String code) {
        runOnUiThread(new Runnable() {
            public void run() { if (web != null) web.evaluateJavascript(code, null); }
        });
    }

    private static WebResourceResponse reply(int status, String mime, byte[] data) {
        Map<String, String> h = new HashMap<String, String>();
        h.put("Cache-Control", "no-store");
        return new WebResourceResponse(mime, mime.startsWith("text/") ? "utf-8" : null, status,
                status == 200 ? "OK" : "Not Found", h, new ByteArrayInputStream(data));
    }

    private WebResourceResponse serve(Uri u) {
        if (!HOST.equals(u.getHost())) return null; // внешние адреса (GitHub для обновления) идут как есть
        try {
            if (HOST.equals(u.getHost())) {
                if ("/index.html".equals(u.getPath())) {
                    try (InputStream in = getAssets().open("index.html")) {
                        return reply(200, "text/html", Packs.readAll(in, 4 << 20));
                    }
                }
                if ("/api/clip".equals(u.getPath())) {
                    String t = u.getQueryParameter("t");
                    if (t != null) {
                        WebResourceResponse r = clip(Packs.norm(t), "1".equals(u.getQueryParameter("builtin")), "1".equals(u.getQueryParameter("ru")), u.getQueryParameter("rv"));
                        if (r != null) return r;
                    }
                }
            }
        } catch (Exception e) {
            // нет записи: страница прочитает фразу системным голосом
        }
        return reply(404, "text/plain", new byte[0]);
    }

    private synchronized WebResourceResponse clip(String key, boolean en, boolean ru, String voice) throws Exception {
        Pack vp = ru && voice != null ? voices.get(voice) : null;
        if (vp != null && vp.clips.get(key) != null) {
            try (ZipFile z = new ZipFile(vp.file)) {
                ZipEntry e = z.getEntry(vp.clips.get(key));
                if (e != null) return reply(200, Packs.mime(vp.clips.get(key)), Packs.readAll(z.getInputStream(e), Packs.MAX_CLIP));
            }
        }
        for (Pack p : packs) {
            String name = p.clips.get(key);
            if (name == null) continue;
            try (ZipFile z = new ZipFile(p.file)) {
                ZipEntry e = z.getEntry(name);
                if (e != null) return reply(200, Packs.mime(name), Packs.readAll(z.getInputStream(e), Packs.MAX_CLIP));
            }
        }
        if (!builtinLoaded) {
            loadBuiltin("voice-en.zip", enClips);
            loadBuiltin("voice-ru.zip", ruClips);
            builtinLoaded = true;
        }
        byte[] data = ru ? ruClips.get(key) : null;
        if (data == null && en) data = enClips.get(key);
        return data == null ? null : reply(200, "audio/mpeg", data);
    }

    private void loadBuiltin(String asset, Map<String, byte[]> out) throws Exception {
        Map<String, byte[]> files = Packs.loadAll(getAssets().open(asset));
        JSONObject phrases = new JSONObject(new String(files.get("pack.json"), "UTF-8")).getJSONObject("phrases");
        Iterator<String> it = phrases.keys();
        while (it.hasNext()) {
            String phrase = it.next();
            byte[] data = files.get(phrases.getString(phrase));
            if (data != null) out.put(Packs.norm(phrase), data);
        }
    }

    private File voiceDir() {
        File d = new File(getFilesDir(), "voices");
        d.mkdirs();
        return d;
    }

    private void loadVoices() {
        File[] fs = voiceDir().listFiles();
        if (fs == null) return;
        for (File f : fs) {
            String n = f.getName();
            if (!n.endsWith(".zip")) continue;
            String id = n.substring(0, n.length() - 4);
            try { Pack p = readPack(f, id); p.id = id; voices.put(id, p); } catch (Exception e) { f.delete(); }
        }
    }

    private void voiceDone(String id, String msg) {
        js("window.__voice&&__voice(" + JSONObject.quote(id) + "," + JSONObject.quote(msg) + ")");
    }

    private void installVoice(String id, String url, String sha) {
        File tmp = new File(voiceDir(), id + ".part");
        try {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            if (c.getResponseCode() != 200) throw new IOException("http " + c.getResponseCode());
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            long total = 0;
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > (200L << 20)) throw new IOException("big");
                    md.update(buf, 0, n);
                    out.write(buf, 0, n);
                }
            }
            StringBuilder h = new StringBuilder();
            for (byte b : md.digest()) h.append(String.format("%02x", b & 0xff));
            if (!h.toString().equalsIgnoreCase(sha)) { tmp.delete(); voiceDone(id, "Файл голоса повреждён"); return; }
            File dst = new File(voiceDir(), id + ".zip");
            dst.delete();
            if (!tmp.renameTo(dst)) throw new IOException("rename");
            Pack p = readPack(dst, id);
            p.id = id;
            synchronized (this) { voices.put(id, p); }
            voiceDone(id, "ok");
        } catch (Exception e) {
            tmp.delete();
            voiceDone(id, "Не удалось скачать голос. Проверьте интернет.");
        }
    }

    private File packDir() {
        File d = new File(getFilesDir(), "packs");
        d.mkdirs();
        return d;
    }

    private Pack readPack(File f, String fallbackName) throws Exception {
        Pack p = new Pack();
        p.file = f;
        p.id = f.getName().replace(".zip", "");
        p.name = fallbackName;
        try (ZipFile z = new ZipFile(f)) {
            ZipEntry manifest = null;
            Enumeration<? extends ZipEntry> en = z.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (e.getName().equals("pack.json") || e.getName().endsWith("/pack.json")) manifest = e;
            }
            if (manifest == null) {
                p.clips = Packs.byNames(z);
            } else {
                JSONObject m = new JSONObject(new String(Packs.readAll(z.getInputStream(manifest), Packs.MAX_CLIP), "UTF-8"));
                String base = manifest.getName().substring(0, manifest.getName().length() - "pack.json".length());
                p.name = m.optString("name", fallbackName);
                p.clips = new HashMap<String, String>();
                JSONObject phrases = m.getJSONObject("phrases");
                Iterator<String> it = phrases.keys();
                while (it.hasNext()) {
                    String phrase = it.next();
                    String file = base + phrases.getString(phrase);
                    if (Packs.mime(file) != null && z.getEntry(file) != null) p.clips.put(Packs.norm(phrase), file);
                }
            }
        }
        if (p.clips.isEmpty()) throw new IOException("в архиве нет подходящих записей");
        return p;
    }

    private synchronized void loadUserPacks() {
        File[] files = packDir().listFiles();
        if (files == null) return;
        Arrays.sort(files, Collections.reverseOrder());
        for (File f : files) {
            if (!f.getName().endsWith(".zip")) continue;
            try { packs.add(readPack(f, "Пакет")); } catch (Exception e) { /* повреждённый пакет пропускаем */ }
        }
    }

    private final class Bridge {
        @JavascriptInterface
        public void speak(String id, String text, String lang, float rate) {
            if (!ttsReady || tts.setLanguage(lang.startsWith("ru") ? new Locale("ru", "RU") : Locale.US) < 0) {
                js("window.__tts&&__tts(" + JSONObject.quote(id) + ")");
                return;
            }
            tts.setSpeechRate(rate);
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id);
        }

        @JavascriptInterface
        public void downloadUpdate(final String url) {
            if (url == null || !url.startsWith(REPO_URL)) return;
            runOnUiThread(new Runnable() { public void run() { startUpdate(url); } });
        }

        @JavascriptInterface
        public void openUrl(final String url) {
            if (url == null || !url.startsWith("https://github.com/borizzzru-dot/english-kids-app/")) return;
            runOnUiThread(new Runnable() {
                public void run() {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
                    catch (Exception e) { /* нет браузера */ }
                }
            });
        }

        @JavascriptInterface
        public void installVoice(final String id, final String url, final String sha) {
            if (id == null || !id.matches("[a-z0-9-]{1,40}") || url == null || !url.startsWith(VOICE_BASE) || sha == null || sha.length() != 64) return;
            new Thread(new Runnable() { public void run() { MainActivity.this.installVoice(id, url, sha); } }).start();
        }

        @JavascriptInterface
        public String listVoices() {
            synchronized (MainActivity.this) { return new JSONArray(voices.keySet()).toString(); }
        }

        @JavascriptInterface
        public void deleteVoice(String id) {
            if (id == null || !id.matches("[a-z0-9-]{1,40}")) return;
            synchronized (MainActivity.this) {
                Pack p = voices.remove(id);
                if (p != null) p.file.delete();
            }
        }

        // настройки и прогресс хранятся ещё и в файле приложения: переживают обновление и очистку кэша WebView
        @JavascriptInterface
        public String loadState() {
            try (InputStream in = new java.io.FileInputStream(new File(getFilesDir(), "state.json"))) {
                return new String(Packs.readAll(in, 4 << 20), "UTF-8");
            } catch (Exception e) { return "{}"; }
        }

        @JavascriptInterface
        public void saveState(String json) {
            if (json == null || json.length() > (4 << 20)) return;
            try {
                File tmp = new File(getFilesDir(), "state.json.part");
                try (OutputStream out = new FileOutputStream(tmp)) { out.write(json.getBytes("UTF-8")); }
                tmp.renameTo(new File(getFilesDir(), "state.json"));
            } catch (Exception e) { /* не критично */ }
        }

        @JavascriptInterface
        public void stop() { if (ttsReady) tts.stop(); }

        @JavascriptInterface
        public String listPacks() {
            synchronized (MainActivity.this) {
                JSONArray a = new JSONArray();
                try {
                    for (Pack p : packs) a.put(new JSONObject().put("id", p.id).put("name", p.name).put("count", p.clips.size()));
                } catch (JSONException e) { /* не бывает */ }
                return a.toString();
            }
        }

        @JavascriptInterface
        public void deletePack(String id) {
            synchronized (MainActivity.this) {
                for (Iterator<Pack> it = packs.iterator(); it.hasNext(); ) {
                    Pack p = it.next();
                    if (p.id.equals(id)) { p.file.delete(); it.remove(); }
                }
            }
        }

        @JavascriptInterface
        public void pickPack() {
            runOnUiThread(new Runnable() {
                public void run() {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    try { startActivityForResult(i, PICK); }
                    catch (Exception e) { packMessage("Не найдено приложение для выбора файлов"); }
                }
            });
        }
    }

    private void packMessage(String m) { js("window.onPack&&onPack(" + JSONObject.quote(m) + ")"); }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || result != Activity.RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        new Thread(new Runnable() {
            public void run() { addPack(uri); }
        }).start();
    }

    private void addPack(Uri uri) {
        File f = new File(packDir(), System.currentTimeMillis() + ".zip");
        try {
            try (InputStream in = getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(f)) {
                byte[] buf = new byte[65536];
                long total = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > (200L << 20)) throw new IOException("файл больше 200 МБ");
                    out.write(buf, 0, n);
                }
            }
            String name = String.valueOf(uri.getLastPathSegment());
            name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf(':')) + 1).replace(".zip", "");
            Pack p = readPack(f, name);
            synchronized (this) { packs.add(0, p); }
            packMessage("Добавлено записей: " + p.clips.size());
        } catch (Exception e) {
            f.delete();
            packMessage("Не получилось добавить пакет: проверьте, что это ZIP с записями");
        }
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.__back?__back():false", new ValueCallback<String>() {
            public void onReceiveValue(String handled) { if (!"true".equals(handled)) finish(); }
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (ttsReady) tts.stop();
        js("window.__pause&&__pause()");
        web.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
    }

    @Override
    protected void onDestroy() {
        if (tts != null) tts.shutdown();
        if (updRx != null) { try { unregisterReceiver(updRx); } catch (Exception e) { /* уже снят */ } }
        super.onDestroy();
    }
}
