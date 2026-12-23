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
    android.widget.LinearLayout pgBox; WebView pgWeb; android.widget.TextView pgTitle; // v1.74.0: library pages inside the app
    ValueCallback<Uri[]> fileCb;
    WebChromeClient.FileChooserParams chooserParams; Uri camUri;
    PermissionRequest pendingWeb; ArrayList<String> pendingWebRes;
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
        web.addJavascriptInterface(new SecureBridge(), "AndroidSecure");
        web.addJavascriptInterface(new VideoBridge(), "AndroidVideo");
        web.addJavascriptInterface(new PageBridge(), "AndroidPage");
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
                // H7: only our own site (and the call service) may load inside this WebView, because the native bridges are injected into whatever page loads here.
                // Any other address (including *.firebaseapp.com, which anyone can host a page on) opens in the external browser.
                if ("https".equals(u.getScheme()) && (h.equals(HOST) || h.equals("meet.jit.si"))) return false;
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
                // H7: camera / microphone only for our own page and the call service
                Uri ro = req.getOrigin(); String rh = ro == null || ro.getHost() == null ? "" : ro.getHost();
                if (!"https".equals(ro == null ? "" : ro.getScheme()) || !(rh.equals(HOST) || rh.equals("meet.jit.si"))) { req.deny(); return; }
                // v1.90.0: microphone and camera are asked for SEPARATELY and only what the page asked for is granted:
                // a microphone-only request needs RECORD_AUDIO only (no camera involved), a camera request needs CAMERA only.
                ArrayList<String> res = new ArrayList<>(), need = new ArrayList<>();
                for (String r : req.getResources()) {
                    if (r.equals(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) { res.add(r); if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.RECORD_AUDIO); }
                    if (r.equals(PermissionRequest.RESOURCE_VIDEO_CAPTURE)) { res.add(r); setSecure(true); if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.CAMERA); }
                }
                if (res.isEmpty()) { req.deny(); return; }
                if (need.isEmpty()) { req.grant(res.toArray(new String[0])); return; }
                if (pendingWeb != null) { try { pendingWeb.deny(); } catch (Exception e) {} }
                pendingWeb = req; pendingWebRes = res; requestPermissions(need.toArray(new String[0]), 11);
            }
            @Override public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) {
                if (origin == null || !origin.equals("https://" + HOST)) { cb.invoke(origin, false, false); return; } // H7: location only for our own page
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) { cb.invoke(origin, true, false); return; }
                pendingGeo = cb; pendingGeoOrigin = origin; requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 12);
            }
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCb != null) fileCb.onReceiveValue(null); fileCb = cb; chooserParams = p;
                // v1.68.0: an image input marked capture="environment" (the camera buttons of "حلّ مسألة" and the AI helper) offers two choices: take a photo / pick from the gallery
                if (wantsPhotoChoice(p)) { showPhotoChoice(); return true; }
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
    /** v1.68.0: صورة بالكاميرا أو من المعرض. تُعرض النافذة فقط لحقل صور (image/*) عليه capture، وإلا يعمل المنتقي العادي كما كان. */
    static boolean wantsPhotoChoice(WebChromeClient.FileChooserParams p) {
        if (p == null || !p.isCaptureEnabled()) return false;
        String[] a = p.getAcceptTypes();
        if (a == null || a.length == 0) return false;
        boolean any = false;
        for (String t : a) { if (t == null || t.trim().isEmpty()) continue; if (!t.trim().toLowerCase(Locale.ROOT).startsWith("image/")) return false; any = true; }
        return any;
    }
    void cancelFile() { if (fileCb != null) { fileCb.onReceiveValue(null); fileCb = null; } }
    void showPhotoChoice() {
        try {
            new AlertDialog.Builder(this).setTitle("إضافة صورة")
                .setItems(new String[]{"📷 التقاط صورة", "🖼️ من المعرض"}, (d, i) -> { if (i == 0) takePhoto(); else pickFromGallery(); })
                .setOnCancelListener(d -> cancelFile()).show();
        } catch (Exception e) { cancelFile(); }
    }
    void pickFromGallery() {
        try { startActivityForResult(chooserParams.createIntent(), 21); } catch (Exception e) { cancelFile(); }
    }
    /** الكاميرا مباشرة: تحتاج إذن CAMERA (مُعلَن في المانيفست فيجب طلبه وقت التشغيل وإلا تفشل النية) */
    void takePhoto() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{Manifest.permission.CAMERA}, 14); return; }
        try {
            File dir = new File(getCacheDir(), "cap"); dir.mkdirs();
            File[] old = dir.listFiles(); if (old != null) for (File f : old) f.delete();
            File f = new File(dir, "cap_" + System.currentTimeMillis() + ".jpg");
            camUri = Uri.parse("content://" + getPackageName() + ".cap/" + f.getName());
            Intent i = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).putExtra(android.provider.MediaStore.EXTRA_OUTPUT, camUri)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.setClipData(android.content.ClipData.newRawUri("", camUri));
            startActivityForResult(i, 22);
        } catch (Exception e) {
            cancelFile();
            android.widget.Toast.makeText(this, "تعذّر فتح الكاميرا. اختر من المعرض.", android.widget.Toast.LENGTH_LONG).show();
        }
    }
    boolean have(ArrayList<String> p) { for (String x : p) if (checkSelfPermission(x) != PackageManager.PERMISSION_GRANTED) return false; return true; }
    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        boolean ok = res.length > 0; for (int r : res) if (r != PackageManager.PERMISSION_GRANTED) ok = false;
        if (code == 11 && pendingWeb != null) {
            // v1.90.0: grant each requested resource whose Android permission is now held (mic without camera, camera without mic)
            ArrayList<String> okRes = new ArrayList<>();
            if (pendingWebRes != null) for (String r : pendingWebRes) {
                if (r.equals(PermissionRequest.RESOURCE_AUDIO_CAPTURE) && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) okRes.add(r);
                if (r.equals(PermissionRequest.RESOURCE_VIDEO_CAPTURE) && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) okRes.add(r);
            }
            if (okRes.isEmpty()) pendingWeb.deny(); else pendingWeb.grant(okRes.toArray(new String[0]));
            pendingWeb = null; pendingWebRes = null;
        }
        if (code == 12 && pendingGeo != null) { pendingGeo.invoke(pendingGeoOrigin, ok, false); pendingGeo = null; }
        if (code == 13) { if (ok) srStart(); else js("window.__srEvt&&window.__srEvt('error','not-allowed')"); }
        if (code == 14) {
            if (ok) takePhoto();
            else { cancelFile(); android.widget.Toast.makeText(this, "اسمح للتطبيق باستعمال الكاميرا من إعدادات الهاتف، أو اختر من المعرض.", android.widget.Toast.LENGTH_LONG).show(); }
        }
    }
    @Override protected void onActivityResult(int rq, int rs, Intent d) {
        if (rq == 21 && fileCb != null) { fileCb.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(rs, d)); fileCb = null; }
        if (rq == 22 && fileCb != null) {
            Uri[] r = null;
            try {
                File f = new File(new File(getCacheDir(), "cap"), camUri.getLastPathSegment());
                if (rs == RESULT_OK && f.length() > 0) r = new Uri[]{camUri};
            } catch (Exception e) {}
            fileCb.onReceiveValue(r); fileCb = null;
        }
    }
    @Override public void onBackPressed() { if (pgBox != null) { if (pgWeb != null && pgWeb.canGoBack()) pgWeb.goBack(); else closePage(); return; } if (vidCustom != null) { closeVideoFull(); return; } if (vidBox != null) { if (vidWeb != null && vidWeb.canGoBack()) vidWeb.goBack(); else closeVideo(); return; } if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); web.saveState(b); }
    @Override protected void onDestroy() { try { closePage(); } catch (Exception e) {} try { closeVideo(); } catch (Exception e) {} if (sr != null) sr.destroy(); if (tts != null) tts.shutdown(); super.onDestroy(); }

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
        else if (p.startsWith("/embed/")) id = p.substring(p.indexOf('/', 1) + 1);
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
    /** نوع الرابط داخل شاشة الفيديوهات: 1 نتائج بحث، 2 صفحة مشاهدة، 3 مشغّل مضمّن، 0 ممنوع. */
    static int vidKind(Uri u) {
        if (!ytOk(u)) return 0;
        String h = u.getHost().toLowerCase(Locale.ROOT), p = u.getPath() == null ? "" : u.getPath();
        if (h.equals("youtu.be")) return videoId(u) != null ? 2 : 0;
        if (h.contains("nocookie")) return p.startsWith("/embed/") ? 3 : 0;
        if (p.equals("/results") || p.equals("/results/")) return 1;
        if (p.equals("/watch")) return videoId(u) != null ? 2 : 0;
        if (p.startsWith("/embed/")) return 3;
        return 0;
    }
    static final String PFX = "شرح", SFX = "منهج عراقي";
    /** من عبارة البحث "شرح + الموضوع + المادة + الصف + منهج عراقي" نستخرج الوسط الذي يعدّله الطالب. */
    static String topicOf(String q) {
        if (q == null) return "";
        q = q.trim();
        if (q.startsWith(PFX)) q = q.substring(PFX.length()).trim();
        if (q.endsWith(SFX)) q = q.substring(0, q.length() - SFX.length()).trim();
        return q;
    }
    static String resultsUrl(String topic) {
        return "https://m.youtube.com/results?search_query=" + Uri.encode(PFX + " " + topic.trim() + " " + SFX);
    }
    String vidTopic = ""; android.widget.TextView vidTitle; android.widget.EditText vidEdit; String vidJs;
    static String kwJson(String topic) {
        JSONArray a = new JSONArray();
        for (String w : topic.split("\\s+")) if (w.length() >= 3 && !w.matches("[0-9]+")) a.put(w);
        return a.toString();
    }
    void setTopic(String topic) {
        vidTopic = topic == null ? "" : topic.trim();
        if (vidTitle != null) vidTitle.setText("🎬 فيديوهات" + (vidTopic.isEmpty() ? "" : ": " + vidTopic));
        if (vidEdit != null && !vidEdit.getText().toString().equals(vidTopic)) vidEdit.setText(vidTopic);
    }
    /** يحقن CSS وفلتر المواضيع (assets/vidfilter.js) في صفحة يوتيوب. */
    void injectVid(WebView v) {
        if (v == null) return;
        try {
            if (vidJs == null) {
                InputStream in = getAssets().open("vidfilter.js");
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream(); byte[] buf = new byte[4096]; int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                in.close(); vidJs = bo.toString("UTF-8");
            }
            v.evaluateJavascript("window.__stKw=" + kwJson(vidTopic) + ";" + vidJs, null);
        } catch (Exception e) {}
    }
    void vidSearch(String topic) {
        topic = topicOf(topic);
        if (topic.isEmpty() || vidWeb == null) return;
        setTopic(topic);
        vidWeb.loadUrl(resultsUrl(topic));
    }
    android.widget.Button vbtn(String text, float d) {
        android.widget.Button b = new android.widget.Button(this); b.setText(text); b.setTextColor(0xFFFFFFFF); b.setAllCaps(false); b.setTextSize(14);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setColor(0x33FFFFFF); g.setCornerRadius(18 * d); g.setStroke((int) d, 0x66FFFFFF);
        b.setBackground(g); b.setMinHeight(0); b.setMinimumHeight(0); b.setMinWidth(0); b.setMinimumWidth(0); b.setPadding((int) (14 * d), (int) (8 * d), (int) (14 * d), (int) (8 * d));
        return b;
    }
    void openVideo(String url) {
        Uri u = Uri.parse(url);
        int k0 = vidKind(u);
        if (k0 == 0) return;
        final String vid0 = k0 == 1 ? null : videoId(u);
        if (k0 == 1) { String t = topicOf(u.getQueryParameter("search_query")); if (!t.isEmpty() || vidBox == null) setTopic(t); }
        if (vidBox != null) { if (vid0 != null) playEmbed(vid0); else vidWeb.loadUrl(url); return; }
        float d = getResources().getDisplayMetrics().density;
        vidBox = new android.widget.LinearLayout(this);
        vidBox.setOrientation(android.widget.LinearLayout.VERTICAL);
        vidBox.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        vidBox.setBackgroundColor(0xFF0F172A);
        vidBox.setClickable(true);
        android.widget.LinearLayout head = new android.widget.LinearLayout(this);
        head.setOrientation(android.widget.LinearLayout.VERTICAL); head.setBackgroundColor(0xFF0E7C86);
        head.setPadding((int) (8 * d), (int) (8 * d), (int) (8 * d), (int) (8 * d));
        android.widget.LinearLayout bar = new android.widget.LinearLayout(this);
        bar.setOrientation(android.widget.LinearLayout.HORIZONTAL); bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        android.widget.Button back = vbtn("رجوع ›", d);
        back.setOnClickListener(v -> { if (vidWeb != null && vidWeb.canGoBack()) vidWeb.goBack(); else closeVideo(); });
        vidTitle = new android.widget.TextView(this); vidTitle.setTextColor(0xFFFFFFFF); vidTitle.setTextSize(16); vidTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        vidTitle.setGravity(android.view.Gravity.CENTER); vidTitle.setSingleLine(true); vidTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        vidTitle.setPadding((int) (8 * d), 0, (int) (8 * d), 0);
        android.widget.Button close = vbtn("✕ إغلاق", d);
        close.setOnClickListener(v -> closeVideo());
        bar.addView(back, new android.widget.LinearLayout.LayoutParams(-2, -2));
        bar.addView(vidTitle, new android.widget.LinearLayout.LayoutParams(0, -2, 1f));
        bar.addView(close, new android.widget.LinearLayout.LayoutParams(-2, -2));
        head.addView(bar, new android.widget.LinearLayout.LayoutParams(-1, -2));
        android.widget.LinearLayout sb = new android.widget.LinearLayout(this);
        sb.setOrientation(android.widget.LinearLayout.HORIZONTAL); sb.setGravity(android.view.Gravity.CENTER_VERTICAL);
        android.widget.LinearLayout.LayoutParams sp = new android.widget.LinearLayout.LayoutParams(-1, -2); sp.topMargin = (int) (8 * d);
        vidEdit = new android.widget.EditText(this); vidEdit.setHint("عدّل الموضوع ثم اضغط بحث"); vidEdit.setSingleLine(true);
        vidEdit.setTextColor(0xFF0F172A); vidEdit.setHintTextColor(0xFF64748B); vidEdit.setTextSize(15);
        vidEdit.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        android.graphics.drawable.GradientDrawable eg = new android.graphics.drawable.GradientDrawable(); eg.setColor(0xFFFFFFFF); eg.setCornerRadius(18 * d);
        vidEdit.setBackground(eg); vidEdit.setPadding((int) (14 * d), (int) (8 * d), (int) (14 * d), (int) (8 * d));
        android.widget.Button go = vbtn("بحث", d);
        Runnable doSearch = () -> {
            vidSearch(vidEdit.getText().toString());
            try { ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(vidEdit.getWindowToken(), 0); } catch (Exception e) {}
            vidEdit.clearFocus();
        };
        go.setOnClickListener(v -> doSearch.run());
        vidEdit.setOnEditorActionListener((tv, id, ev) -> { doSearch.run(); return true; });
        android.widget.LinearLayout.LayoutParams ep = new android.widget.LinearLayout.LayoutParams(0, -2, 1f); ep.setMarginEnd((int) (8 * d));
        sb.addView(vidEdit, ep);
        sb.addView(go, new android.widget.LinearLayout.LayoutParams(-2, -2));
        head.addView(sb, sp);
        vidBox.addView(head, new android.widget.LinearLayout.LayoutParams(-1, -2));
        setTopic(vidTopic);
        vidWeb = new WebView(this);
        WebSettings s = vidWeb.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false);
        s.setUserAgentString("Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36");
        CookieManager.getInstance().setAcceptThirdPartyCookies(vidWeb, true);
        vidWeb.addJavascriptInterface(new VidJs(), "StudyVid");
        vidWeb.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (isExternalAppScheme(u)) {
                    String fb = "intent".equalsIgnoreCase(u.getScheme()) ? fromIntentUrl(u) : null;
                    if (fb != null) { Uri f = Uri.parse(fb); int fk = vidKind(f); if (fk == 2) playEmbed(videoId(f)); }
                    return true;
                }
                int k = vidKind(u);
                if (k == 2) { playEmbed(videoId(u)); return true; }
                return k == 0;
            }
            @Override public void onPageStarted(WebView v, String url, android.graphics.Bitmap f) { injectVid(v); }
            @Override public void onPageFinished(WebView v, String url) { injectVid(v); }
            /** تنقّل داخل الصفحة (pushState) إلى مكان ممنوع: ارجع فوراً. */
            @Override public void doUpdateVisitedHistory(WebView v, String url, boolean isReload) {
                injectVid(v);
                Uri u = Uri.parse(url == null ? "" : url);
                if (!"https".equals(u.getScheme()) || !ytOk(u)) return;
                int k = vidKind(u);
                if (k == 1 || k == 3) return;
                final String id = k == 2 ? videoId(u) : null;
                v.post(() -> {
                    if (vidWeb == null) return;
                    if (vidWeb.canGoBack()) vidWeb.goBack(); else vidWeb.loadUrl(resultsUrl(vidTopic.isEmpty() ? "درس" : vidTopic));
                    if (id != null) vidWeb.postDelayed(() -> { if (vidWeb != null) playEmbed(id); }, 350);
                });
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
        vidWeb = null; vidBox = null; vidTitle = null; vidEdit = null; vidTopic = "";
    }
    class VidJs {
        @JavascriptInterface public void play(final String id) { if (id != null && id.matches("[A-Za-z0-9_-]{6,15}")) runOnUiThread(() -> playEmbed(id)); }
    }
    class VideoBridge {
        @JavascriptInterface public void open(String url) { runOnUiThread(() -> openVideo(url)); }
        @JavascriptInterface public void close() { runOnUiThread(() -> closeVideo()); }
    }

    /** v1.74.0: صفحات المكتبات (الشاملة، العتبات، رافد، OpenStax، LibreTexts، archive.org) داخل التطبيق: WebView منفصل بلا أي جسر أصلي، لمضيفات معروفة فقط (https)، مع رجوع وإغلاق. روابط غيرها داخل الصفحة تُحجب. */
    static boolean pageOk(Uri u) {
        if (u == null || !"https".equals(u.getScheme()) || u.getHost() == null) return false;
        String h = u.getHost().toLowerCase(Locale.ROOT);
        String[] ok = {"shamela.ws", "imamhussain.org", "alkafeel.net", "rafed.net", "archive.org", "openstax.org", "libretexts.org"};
        for (String d : ok) if (h.equals(d) || h.endsWith("." + d)) return true;
        return false;
    }
    void openPage(String url, String title) {
        Uri u = Uri.parse(url == null ? "" : url);
        if (!pageOk(u)) { try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception e) {} return; }
        if (pgBox != null) { if (pgTitle != null) pgTitle.setText(title == null ? "" : title); pgWeb.loadUrl(url); return; }
        float d = getResources().getDisplayMetrics().density;
        pgBox = new android.widget.LinearLayout(this);
        pgBox.setOrientation(android.widget.LinearLayout.VERTICAL);
        pgBox.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        pgBox.setBackgroundColor(0xFF0F172A);
        pgBox.setClickable(true);
        android.widget.LinearLayout bar = new android.widget.LinearLayout(this);
        bar.setOrientation(android.widget.LinearLayout.HORIZONTAL); bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(0xFF0E7C86);
        bar.setPadding((int) (8 * d), (int) (8 * d), (int) (8 * d), (int) (8 * d));
        android.widget.Button back = vbtn("رجوع ›", d);
        back.setOnClickListener(v -> { if (pgWeb != null && pgWeb.canGoBack()) pgWeb.goBack(); else closePage(); });
        pgTitle = new android.widget.TextView(this); pgTitle.setText(title == null ? "" : title);
        pgTitle.setTextColor(0xFFFFFFFF); pgTitle.setTextSize(16); pgTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        pgTitle.setGravity(android.view.Gravity.CENTER); pgTitle.setSingleLine(true); pgTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        pgTitle.setPadding((int) (8 * d), 0, (int) (8 * d), 0);
        android.widget.Button close = vbtn("✕ إغلاق", d);
        close.setOnClickListener(v -> closePage());
        bar.addView(back, new android.widget.LinearLayout.LayoutParams(-2, -2));
        bar.addView(pgTitle, new android.widget.LinearLayout.LayoutParams(0, -2, 1f));
        bar.addView(close, new android.widget.LinearLayout.LayoutParams(-2, -2));
        pgBox.addView(bar, new android.widget.LinearLayout.LayoutParams(-1, -2));
        pgWeb = new WebView(this);
        WebSettings s = pgWeb.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false);
        pgWeb.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView wv, WebResourceRequest rq) {
                Uri t = rq.getUrl();
                if (isExternalAppScheme(t)) return true;
                return !pageOk(t); // true = block links that leave the allowed sites
            }
        });
        pgWeb.setDownloadListener((dUrl, ua, cd, mime, len) -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(dUrl))); } catch (Exception e) {} });
        pgBox.addView(pgWeb, new android.widget.LinearLayout.LayoutParams(-1, 0, 1f));
        root.addView(pgBox, new android.widget.FrameLayout.LayoutParams(-1, -1));
        pgWeb.loadUrl(url);
    }
    void closePage() {
        if (pgBox == null) return;
        root.removeView(pgBox);
        try { pgWeb.loadUrl("about:blank"); pgWeb.destroy(); } catch (Exception e) {}
        pgWeb = null; pgBox = null; pgTitle = null;
    }
    class PageBridge {
        @JavascriptInterface public void open(String url, String title) { runOnUiThread(() -> openPage(url, title)); }
        @JavascriptInterface public void close() { runOnUiThread(() -> closePage()); }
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
    /** Roadmap phase 1: while the camera is on, the window is FLAG_SECURE (screenshots / screen recording are blocked, the screen shows black in them). */
    void setSecure(final boolean on) {
        runOnUiThread(new Runnable() { public void run() {
            if (on) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
            else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        } });
    }
    class SecureBridge {
        @JavascriptInterface public void set(boolean on) { setSecure(on); }
        /** true on Android 14+, where the app is also told when someone tries to capture the screen. */
        @JavascriptInterface public boolean canDetect() { return Build.VERSION.SDK_INT >= 34; }
    }
    Object capCb;
    @Override protected void onStart() {
        super.onStart();
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                if (capCb == null) capCb = (Activity.ScreenCaptureCallback) () -> js("window.__scrCap&&window.__scrCap()");
                registerScreenCaptureCallback(getMainExecutor(), (Activity.ScreenCaptureCallback) capCb);
            } catch (Exception e) {}
        }
    }
    @Override protected void onStop() {
        if (Build.VERSION.SDK_INT >= 34 && capCb != null) { try { unregisterScreenCaptureCallback((Activity.ScreenCaptureCallback) capCb); } catch (Exception e) {} }
        super.onStop();
    }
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
