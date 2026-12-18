package io.github.bassim32.twa;

import android.Manifest;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.Locale;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONArray;
import org.json.JSONObject;
import android.app.AlertDialog;
import android.view.View;
import android.webkit.*;
import java.util.ArrayList;

/** تطبيق "دراسة حول العالم": نافذة WebView كاملة بدون أي شريط متصفح أو زر مشاركة. */
public class MainActivity extends Activity {
    static final String HOME = "https://bassim32.github.io/study-world/";
    static final String HOST = "bassim32.github.io";
    WebView web;
    android.widget.FrameLayout root;
    android.widget.LinearLayout vidBox; WebView vidWeb; View vidCustom; WebChromeClient.CustomViewCallback vidCustomCb;
    ValueCallback<Uri[]> fileCb;
    PermissionRequest pendingWeb;
    GeolocationPermissions.Callback pendingGeo; String pendingGeoOrigin;
    TextToSpeech tts; boolean ttsReady = false;
    SpeechRecognizer sr; boolean srCont = false, srRunning = false; String srLang = "ar-IQ";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        root = new android.widget.FrameLayout(this);
        root.addView(web, new android.widget.FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false); s.setGeolocationEnabled(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(true);
        s.setUserAgentString(s.getUserAgentString().replace("; wv", "") + " StudyApp/2.0");
        CookieManager.getInstance().setAcceptCookie(true);
        web.addJavascriptInterface(new Bridge(), "AndroidSR");
        web.addJavascriptInterface(new TtsBridge(), "AndroidTTS");
        web.addJavascriptInterface(new NetBridge(), "AndroidNet");
        web.addJavascriptInterface(new NotifBridge(), "AndroidNotif");
        web.addJavascriptInterface(new VideoBridge(), "AndroidVideo");
        tts = new TextToSpeech(this, st -> {
            ttsReady = (st == TextToSpeech.SUCCESS);
            if (ttsReady) tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { js("window.__ttsEvt&&window.__ttsEvt(" + id + ",'start')"); }
                @Override public void onDone(String id) { js("window.__ttsEvt&&window.__ttsEvt(" + id + ",'end')"); }
                @Override public void onError(String id) { js("window.__ttsEvt&&window.__ttsEvt(" + id + ",'error')"); }
            });
        });
        web.setDownloadListener((url, ua, cd, mime, len) -> {
            try {
                DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
                r.setMimeType(mime); r.allowScanningByMediaScanner();
                r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, URLUtil.guessFileName(url, cd, mime));
                ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
            } catch (Exception e) { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl(); String h = u.getHost() == null ? "" : u.getHost();
                if (ytOk(u)) { openVideo(u.toString()); return true; }
                if (isExternalAppScheme(u)) return true;
                if (h.equals(HOST) || h.endsWith(".firebaseapp.com") || h.equals("meet.jit.si")) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception e) {}
                return true;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (u != null && "satdl.invalid".equals(u.getHost())) {
                    String id = String.valueOf(u.getPath()).replaceAll("[^A-Za-z0-9]", "");
                    File f = new File(getCacheDir(), "dl_" + id);
                    HashMap<String, String> h = new HashMap<>(); h.put("Access-Control-Allow-Origin", "*");
                    try {
                        if (f.exists()) return new WebResourceResponse("application/octet-stream", null, 200, "OK", h, new FileInputStream(f));
                    } catch (Exception e) {}
                    return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", h, new java.io.ByteArrayInputStream(new byte[0]));
                }
                return super.shouldInterceptRequest(v, r);
            }
            @Override public void onPageStarted(WebView v, String url, android.graphics.Bitmap f) { v.evaluateJavascript(POLYFILL, null); v.evaluateJavascript(TTS_POLY, null); }
            @Override public void onPageFinished(WebView v, String url) { v.evaluateJavascript(POLYFILL, null); v.evaluateJavascript(TTS_POLY, null); }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onPermissionRequest(PermissionRequest req) {
                ArrayList<String> need = new ArrayList<>();
                for (String r : req.getResources()) {
                    if (r.equals(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) need.add(Manifest.permission.RECORD_AUDIO);
                    if (r.equals(PermissionRequest.RESOURCE_VIDEO_CAPTURE)) need.add(Manifest.permission.CAMERA);
                }
                if (need.isEmpty() || have(need)) { req.grant(req.getResources()); return; }
                pendingWeb = req; requestPermissions(need.toArray(new String[0]), 11);
            }
            @Override public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) {
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) { cb.invoke(origin, true, false); return; }
                pendingGeo = cb; pendingGeoOrigin = origin; requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 12);
            }
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCb != null) fileCb.onReceiveValue(null); fileCb = cb;
                try { startActivityForResult(p.createIntent(), 21); } catch (Exception e) { fileCb = null; return false; }
                return true;
            }
        });
        if (b != null) web.restoreState(b); else web.loadUrl(HOME);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        watchDownload();
        checkUpdate();
    }
    /** عند انتهاء تنزيل التحديث يُفتح مثبّت الحزمة مباشرة. */
    void watchDownload() {
        android.content.BroadcastReceiver rc = new android.content.BroadcastReceiver() {
            @Override public void onReceive(android.content.Context c, Intent i) {
                long id = i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                if (id != getSharedPreferences("upd", MODE_PRIVATE).getLong("dl_id", -2)) return;
                try {
                    Uri u = ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).getUriForDownloadedFile(id);
                    if (u == null) return;
                    Intent in = new Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(in);
                } catch (Exception e) {}
            }
        };
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(rc, new android.content.IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), android.content.Context.RECEIVER_EXPORTED);
        else registerReceiver(rc, new android.content.IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE));
    }
    /** تحديث تلقائي: يقارن رقم البناء الحالي بآخر Release منشور ويعرض نافذة تحديث. */
    void checkUpdate() {
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL("https://api.github.com/repos/Bassim32/study-android/releases/latest").openConnection();
                c.setConnectTimeout(8000); c.setReadTimeout(8000); c.setRequestProperty("Accept", "application/vnd.github+json");
                if (c.getResponseCode() != 200) return;
                java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(c.getInputStream()));
                StringBuilder sb = new StringBuilder(); String ln; while ((ln = br.readLine()) != null) sb.append(ln);
                JSONObject o = new JSONObject(sb.toString());
                /* the release states its versionCode in the notes ("versionCode=1900"); only a plain "build-<run>" tag is a fallback (= run*100, the same formula the workflow uses). Anything else (drafts, other tags) is ignored. */
                java.util.regex.Matcher mc = java.util.regex.Pattern.compile("versionCode=(\\d+)").matcher(o.optString("body", ""));
                java.util.regex.Matcher mt = java.util.regex.Pattern.compile("^build-(\\d+)$").matcher(o.getString("tag_name"));
                if (!mc.find() && !mt.matches()) return;
                long latest = mc.find(0) ? Long.parseLong(mc.group(1)) : Long.parseLong(mt.group(1)) * 100L;
                android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
                long cur = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
                JSONArray as = o.getJSONArray("assets");
                if (latest <= cur || as.length() == 0) return;
                final String tag = o.getString("tag_name");
                final android.content.SharedPreferences sp = getSharedPreferences("upd", MODE_PRIVATE);
                if (tag.equals(sp.getString("later_tag", "")) && System.currentTimeMillis() - sp.getLong("later_at", 0) < 12L * 3600000L) return;
                final String url = as.getJSONObject(0).getString("browser_download_url");
                runOnUiThread(() -> new AlertDialog.Builder(MainActivity.this)
                    .setTitle("يتوفر تحديث جديد").setMessage("نسخة أحدث من التطبيق جاهزة. اضغط تحديث وسيُفتح المثبّت بعد التنزيل.")
                    .setPositiveButton("تحديث", (d, w) -> {
                        try {
                            DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                            long old = sp.getLong("dl_id", -1); if (old != -1) { try { dm.remove(old); } catch (Exception e2) {} }
                            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
                            r.setMimeType("application/vnd.android.package-archive");
                            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                            r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Study-Around-the-World-" + tag + ".apk");
                            long id = dm.enqueue(r); sp.edit().putLong("dl_id", id).apply();
                            android.widget.Toast.makeText(MainActivity.this, "جارٍ تنزيل التحديث… سيُفتح المثبّت تلقائياً", android.widget.Toast.LENGTH_LONG).show();
                        } catch (Exception e) { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
                    }).setNegativeButton("لاحقاً", (d, w) -> sp.edit().putString("later_tag", tag).putLong("later_at", System.currentTimeMillis()).apply()).show());
            } catch (Exception e) {}
        }).start();
    }
    boolean have(ArrayList<String> p) { for (String x : p) if (checkSelfPermission(x) != PackageManager.PERMISSION_GRANTED) return false; return true; }
    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        boolean ok = res.length > 0; for (int r : res) if (r != PackageManager.PERMISSION_GRANTED) ok = false;
        if (code == 11 && pendingWeb != null) { if (ok) pendingWeb.grant(pendingWeb.getResources()); else pendingWeb.deny(); pendingWeb = null; }
        if (code == 12 && pendingGeo != null) { pendingGeo.invoke(pendingGeoOrigin, ok, false); pendingGeo = null; }
        if (code == 13) { if (ok) srStart(); else js("window.__srEvt&&window.__srEvt('error','not-allowed')"); }
    }
    @Override protected void onActivityResult(int rq, int rs, Intent d) {
        if (rq == 21 && fileCb != null) { fileCb.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(rs, d)); fileCb = null; }
    }
    @Override public void onBackPressed() { if (vidCustom != null) { closeVideoFull(); return; } if (vidBox != null) { if (vidWeb != null && vidWeb.canGoBack()) vidWeb.goBack(); else closeVideo(); return; } if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); web.saveState(b); }
    @Override protected void onDestroy() { try { closeVideo(); } catch (Exception e) {} if (sr != null) sr.destroy(); if (tts != null) tts.shutdown(); super.onDestroy(); }

    /** v1.61.2: شاشة الفيديوهات داخل التطبيق — WebView فوق الصفحة، لروابط youtube.com فقط، مع زر رجوع وزر إغلاق وملء الشاشة. */
    static boolean ytOk(Uri u) {
        if (u == null || !"https".equals(u.getScheme()) || u.getHost() == null) return false;
        String h = u.getHost().toLowerCase(Locale.ROOT);
        return h.equals("youtube.com") || h.endsWith(".youtube.com") || h.equals("youtu.be") || h.equals("youtube-nocookie.com") || h.endsWith(".youtube-nocookie.com");
    }
    /** intent:// و vnd.youtube: و market: وأي مخطط يفتح تطبيقاً خارجياً — يُحجب دائماً. */
    static boolean isExternalAppScheme(Uri u) {
        String sc = u == null ? null : u.getScheme(); if (sc == null) return true;
        sc = sc.toLowerCase(Locale.ROOT);
        return sc.equals("intent") || sc.equals("vnd.youtube") || sc.equals("market") || sc.equals("youtube") || sc.equals("android-app");
    }
    /** يستخرج معرّف الفيديو من watch?v= و youtu.be/ID و shorts/ID و embed/ID، أو null. */
    static String videoId(Uri u) {
        if (u == null || u.getHost() == null) return null;
        String h = u.getHost().toLowerCase(Locale.ROOT), p = u.getPath() == null ? "" : u.getPath(), id = null;
        if (h.equals("youtu.be")) id = p.length() > 1 ? p.substring(1) : null;
        else if (p.equals("/watch")) id = u.getQueryParameter("v");
        else if (p.startsWith("/shorts/") || p.startsWith("/embed/") || p.startsWith("/live/")) id = p.substring(p.indexOf('/', 1) + 1);
        if (id == null) return null;
        int sl = id.indexOf('/'); if (sl >= 0) id = id.substring(0, sl);
        return id.matches("[A-Za-z0-9_-]{6,15}") ? id : null;
    }
    /** intent://...;S.browser_fallback_url=...;end — نستخرج رابط يوتيوب منه بدل فتح التطبيق. */
    static String fromIntentUrl(Uri u) {
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("S\\.browser_fallback_url=([^;]+)").matcher(u.toString());
            if (m.find()) return Uri.decode(m.group(1));
        } catch (Exception e) {}
        return null;
    }
    static final String EMBED_REFERER = "https://bassim32.github.io/study-world/";
    /** المشغّل الداخلي youtube-nocookie.com/embed/ID (مع Referer حتى لا يرفضه يوتيوب). */
    void playEmbed(String id) {
        if (vidWeb == null) return;
        HashMap<String, String> hd = new HashMap<>(); hd.put("Referer", EMBED_REFERER);
        vidWeb.loadUrl("https://www.youtube-nocookie.com/embed/" + id + "?autoplay=1&playsinline=1&rel=0&modestbranding=1", hd);
    }
    void openVideo(String url) {
        Uri u = Uri.parse(url);
        if (!ytOk(u)) return;
        final String vid0 = videoId(u);
        if (vidBox != null) { if (vid0 != null) playEmbed(vid0); else vidWeb.loadUrl(url); return; }
        float d = getResources().getDisplayMetrics().density;
        vidBox = new android.widget.LinearLayout(this);
        vidBox.setOrientation(android.widget.LinearLayout.VERTICAL);
        vidBox.setBackgroundColor(0xFF0F172A);
        vidBox.setClickable(true);
        android.widget.LinearLayout bar = new android.widget.LinearLayout(this);
        bar.setOrientation(android.widget.LinearLayout.HORIZONTAL); bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(0xFF0E7C86); bar.setPadding((int) (8 * d), (int) (6 * d), (int) (8 * d), (int) (6 * d));
        android.widget.Button back = new android.widget.Button(this); back.setText("رجوع ›");
        back.setOnClickListener(v -> { if (vidWeb != null && vidWeb.canGoBack()) vidWeb.goBack(); else closeVideo(); });
        android.widget.TextView t = new android.widget.TextView(this); t.setText("🎬 فيديوهات"); t.setTextColor(0xFFFFFFFF); t.setTextSize(16); t.setGravity(android.view.Gravity.CENTER);
        android.widget.Button close = new android.widget.Button(this); close.setText("✕ إغلاق");
        close.setOnClickListener(v -> closeVideo());
        bar.addView(back, new android.widget.LinearLayout.LayoutParams(-2, -2));
        bar.addView(t, new android.widget.LinearLayout.LayoutParams(0, -2, 1f));
        bar.addView(close, new android.widget.LinearLayout.LayoutParams(-2, -2));
        vidBox.addView(bar, new android.widget.LinearLayout.LayoutParams(-1, -2));
        vidWeb = new WebView(this);
        WebSettings s = vidWeb.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false);
        s.setUserAgentString("Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36");
        CookieManager.getInstance().setAcceptThirdPartyCookies(vidWeb, true);
        vidWeb.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (isExternalAppScheme(u)) {
                    String fb = "intent".equalsIgnoreCase(u.getScheme()) ? fromIntentUrl(u) : null;
                    if (fb != null) { Uri f = Uri.parse(fb); if (ytOk(f)) { String id = videoId(f); if (id != null) playEmbed(id); else v.loadUrl(fb); } }
                    return true;
                }
                if (!ytOk(u)) return true;
                String id = videoId(u);
                if (id != null && !String.valueOf(u.getPath()).startsWith("/embed/")) { playEmbed(id); return true; }
                return false;
            }
        });
        vidWeb.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View view, CustomViewCallback cb) {
                if (vidCustom != null) { cb.onCustomViewHidden(); return; }
                vidCustom = view; vidCustomCb = cb;
                view.setBackgroundColor(0xFF000000);
                root.addView(view, new android.widget.FrameLayout.LayoutParams(-1, -1));
                getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
            }
            @Override public void onHideCustomView() { closeVideoFull(); }
        });
        vidBox.addView(vidWeb, new android.widget.LinearLayout.LayoutParams(-1, 0, 1f));
        root.addView(vidBox, new android.widget.FrameLayout.LayoutParams(-1, -1));
        if (vid0 != null) playEmbed(vid0); else vidWeb.loadUrl(url);
    }
    void closeVideoFull() {
        if (vidCustom == null) return;
        root.removeView(vidCustom); vidCustom = null;
        if (vidCustomCb != null) { try { vidCustomCb.onCustomViewHidden(); } catch (Exception e) {} vidCustomCb = null; }
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }
    void closeVideo() {
        closeVideoFull();
        if (vidBox == null) return;
        root.removeView(vidBox);
        try { vidWeb.loadUrl("about:blank"); vidWeb.destroy(); } catch (Exception e) {}
        vidWeb = null; vidBox = null;
    }
    class VideoBridge {
        @JavascriptInterface public void open(String url) { runOnUiThread(() -> openVideo(url)); }
        @JavascriptInterface public void close() { runOnUiThread(() -> closeVideo()); }
    }

    void js(String code) { runOnUiThread(() -> web.evaluateJavascript(code, null)); }
    static String q(String s) { return "'" + s.replace("\\", "\\\\").replace("'", "\\'").replace("\n", " ") + "'"; }

    /** جسر التعرف على الكلام: WebView لا يدعم webkitSpeechRecognition، فنستعمل SpeechRecognizer الأصلي. */
    class Bridge {
        @JavascriptInterface public void start(String lang, boolean cont) {
            srLang = lang; srCont = cont;
            runOnUiThread(() -> {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 13); return; }
                srStart();
            });
        }
        @JavascriptInterface public void stop() { runOnUiThread(() -> { srCont = false; if (sr != null) sr.stopListening(); }); }
        @JavascriptInterface public boolean available() { return SpeechRecognizer.isRecognitionAvailable(MainActivity.this); }
    }
    /** جسر الشبكة: تنزيل ملفات (كتب، صفحات) بدون قيود CORS وتخزينها مؤقتاً ثم قراءتها من الصفحة. */
    class NetBridge {
        @JavascriptInterface public void get(String id, String url, int ms) {
            final String sid = id.replaceAll("[^A-Za-z0-9]", "");
            new Thread(() -> {
                File f = new File(getCacheDir(), "dl_" + sid);
                try {
                    Uri u = Uri.parse(url); String h = u.getHost() == null ? "" : u.getHost();
                    if (!"https".equals(u.getScheme()) || !h.contains(".") || h.matches("(\\d+\\.){3}\\d+") || h.endsWith(".local") || h.endsWith(".internal")) throw new Exception("رابط غير مسموح");
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(20000); c.setReadTimeout(Math.max(10000, ms)); c.setInstanceFollowRedirects(true);
                    c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130 Safari/537.36");
                    c.setRequestProperty("Accept-Language", "ar,en;q=0.8");
                    int code = c.getResponseCode();
                    if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
                    long max = 260L * 1048576, got = 0;
                    try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(f)) {
                        byte[] buf = new byte[65536]; int n;
                        while ((n = in.read(buf)) > 0) { got += n; if (got > max) throw new Exception("الملف كبير جدًا"); out.write(buf, 0, n); }
                    }
                    js("window.__netDone&&window.__netDone(" + q(id) + ",true)");
                } catch (Exception e) {
                    try { f.delete(); } catch (Exception x) {}
                    js("window.__netDone&&window.__netDone(" + q(id) + ",false," + q(String.valueOf(e.getMessage())) + ")");
                }
            }).start();
        }
        /** v1.61.2: يمسح كاش الـ WebView عند تحديث المحتوى كي لا تعود النسخة القديمة. */
        @JavascriptInterface public void clearWebCache() { runOnUiThread(() -> { try { web.clearCache(true); } catch (Exception e) {} }); }
        @JavascriptInterface public void clean(String id) { try { new File(getCacheDir(), "dl_" + id.replaceAll("[^A-Za-z0-9]", "")).delete(); } catch (Exception e) {} }
    }
    /** جسر النطق: WebView لا يوفّر speechSynthesis، فنستعمل TextToSpeech الأصلي. */
    class NotifBridge {
        @JavascriptInterface public boolean allowed() {
            if (Build.VERSION.SDK_INT >= 33) return checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED;
            return true;
        }
        @JavascriptInterface public void ask() {
            if (Build.VERSION.SDK_INT >= 33 && !allowed()) runOnUiThread(new Runnable() { public void run() { requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 31); } });
        }
        @JavascriptInterface public void schedule(int h, int m, String title, String text) { ReminderReceiver.schedule(MainActivity.this, h, m, title, text); }
        @JavascriptInterface public void cancel() { ReminderReceiver.cancel(MainActivity.this); }
        @JavascriptInterface public void show(String title, String text) { ReminderReceiver.show(MainActivity.this, title, text); }
        /** تذكير لمرة واحدة بوقت محدد (مللي ثانية منذ 1970) لحدث أو امتحان في التقويم */
        @JavascriptInterface public void scheduleAt(String id, double whenMs, String title, String text) { ReminderReceiver.scheduleOnce(MainActivity.this, id, (long) whenMs, title, text); }
        @JavascriptInterface public void cancelAt(String id) { ReminderReceiver.cancelOnce(MainActivity.this, id); }
    }

    class TtsBridge {
        @JavascriptInterface public void speak(int id, String text, String lang, float rate, float pitch) {
            runOnUiThread(() -> {
                if (!ttsReady) { js("window.__ttsEvt&&window.__ttsEvt(" + id + ",'error')"); return; }
                int r = tts.setLanguage(Locale.forLanguageTag(lang == null || lang.isEmpty() ? "ar" : lang));
                if (r < 0) tts.setLanguage(new Locale("ar"));
                tts.setSpeechRate(rate > 0 ? rate : 1f); tts.setPitch(pitch > 0 ? pitch : 1f);
                tts.speak(text, TextToSpeech.QUEUE_ADD, null, String.valueOf(id));
            });
        }
        @JavascriptInterface public void cancel() { runOnUiThread(() -> { if (ttsReady) tts.stop(); }); }
    }
    void srStart() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { js("window.__srEvt&&window.__srEvt('error','service-not-allowed')"); return; }
        if (sr == null) {
            sr = SpeechRecognizer.createSpeechRecognizer(this);
            sr.setRecognitionListener(new RecognitionListener() {
                public void onReadyForSpeech(Bundle p) { js("window.__srEvt&&window.__srEvt('start')"); }
                public void onBeginningOfSpeech() {} public void onRmsChanged(float r) {} public void onBufferReceived(byte[] b) {} public void onEndOfSpeech() {}
                public void onEvent(int t, Bundle p) {}
                public void onError(int e) {
                    srRunning = false;
                    if (srCont && (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) { srStart(); return; }
                    js("window.__srEvt&&window.__srEvt('error'," + (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ? "'not-allowed'" : "'no-speech'") + ")");
                    js("window.__srEvt&&window.__srEvt('end')");
                }
                public void onPartialResults(Bundle p) { send(p, false); }
                public void onResults(Bundle p) {
                    send(p, true); srRunning = false;
                    if (srCont) srStart(); else js("window.__srEvt&&window.__srEvt('end')");
                }
                void send(Bundle p, boolean fin) {
                    ArrayList<String> l = p.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (l == null || l.isEmpty()) return;
                    js("window.__srEvt&&window.__srEvt('result'," + q(l.get(0)) + "," + fin + ")");
                }
            });
        }
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, srLang);
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900);
        srRunning = true; sr.startListening(i);
    }

    static final String TTS_POLY = "(function(){if(!window.AndroidTTS||window.__ttsPoly)return;window.__ttsPoly=1;var map={},n=0,pend=0;" +
        "function U(t){this.text=t;this.lang='';this.rate=1;this.pitch=1;this.volume=1;this.voice=null}" +
        "window.__ttsEvt=function(id,t){var u=map[id];if(!u)return;if(t==='start'){u.onstart&&u.onstart({});return}delete map[id];pend=Math.max(0,pend-1);if(t==='error'){u.onerror&&u.onerror({error:'synthesis-failed'})}u.onend&&u.onend({})};" +
        "var ss={speak:function(u){var id=++n;map[id]=u;pend++;AndroidTTS.speak(id,String(u.text||''),u.lang||'ar',u.rate||1,u.pitch||1)},cancel:function(){map={};pend=0;AndroidTTS.cancel()},getVoices:function(){return[]},pause:function(){},resume:function(){},addEventListener:function(){},removeEventListener:function(){}};" +
        "Object.defineProperty(ss,'speaking',{get:function(){return pend>0}});Object.defineProperty(ss,'pending',{get:function(){return pend>1}});Object.defineProperty(ss,'paused',{get:function(){return false}});" +
        "Object.defineProperty(window,'SpeechSynthesisUtterance',{value:U,configurable:true,writable:true});Object.defineProperty(window,'speechSynthesis',{value:ss,configurable:true,writable:true})})();";

    static final String POLYFILL = "(function(){if(window.__srPoly||window.SpeechRecognition||window.webkitSpeechRecognition||!window.AndroidSR)return;window.__srPoly=1;" +
        "var cur=null;window.__srEvt=function(t,a,b){if(!cur)return;var c=cur;if(t==='start'){c.onstart&&c.onstart({})}" +
        "else if(t==='result'){var alt={transcript:a,confidence:.9};var r=[alt];r.isFinal=!!b;r.item=function(i){return this[i]};alt=r;var ev={resultIndex:0,results:[r]};ev.results.item=function(i){return this[i]};c.onresult&&c.onresult(ev)}" +
        "else if(t==='error'){c.onerror&&c.onerror({error:a})}else if(t==='end'){cur=null;c.onend&&c.onend({})}};" +
        "function SR(){this.lang='ar-IQ';this.continuous=false;this.interimResults=false}" +
        "SR.prototype.start=function(){cur=this;AndroidSR.start(this.lang||'ar-IQ',!!this.continuous)};" +
        "SR.prototype.stop=function(){AndroidSR.stop()};SR.prototype.abort=function(){AndroidSR.stop()};" +
        "window.SpeechRecognition=SR;window.webkitSpeechRecognition=SR})();";
}
