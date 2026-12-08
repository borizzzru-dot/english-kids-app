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

    private final List<Pack> packs = new ArrayList<Pack>(); // новые первыми
    private final Map<String, byte[]> enClips = new HashMap<String, byte[]>();
    private final Map<String, byte[]> ruClips = new HashMap<String, byte[]>();
    private boolean builtinLoaded;
    private final Map<String, Map<String, byte[]>> piperClips = new HashMap<String, Map<String, byte[]>>();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        loadUserPacks();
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
            updMsg("Скачиваю обновление… Ход загрузки виден в уведомлениях. Когда файл скачается, появится запрос на установку.");
        } catch (Exception e) {
            updMsg("fail");
        }
    }

    private void installUpdate() {
        try {
            DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            Uri u = dm.getUriForDownloadedFile(updateId);
            if (u == null) { updMsg("fail"); return; }
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(u, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            updMsg("Обновление скачано. Подтвердите установку в открывшемся окне. Если Android попросит разрешение «Установка неизвестных приложений», включите его для English Kids и повторите.");
        } catch (Exception e) {
            updMsg("fail");
        }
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

    private synchronized WebResourceResponse clip(String key, boolean en, boolean ru, String rv) throws Exception {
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
        byte[] data = null;
        if (ru && rv != null && rv.matches("[a-z]{3,10}")) {
            Map<String, byte[]> m = piperClips.get(rv);
            if (m == null) {
                m = new HashMap<String, byte[]>();
                try { loadBuiltin("voice-ru-" + rv + ".zip", m); } catch (Exception e) { m = new HashMap<String, byte[]>(); }
                piperClips.put(rv, m);
            }
            data = m.get(key);
        }
        if (data == null && ru) data = ruClips.get(key);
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
