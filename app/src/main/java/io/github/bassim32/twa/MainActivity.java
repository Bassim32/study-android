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
import android.view.View;
import android.webkit.*;
import java.util.ArrayList;

/** تطبيق "دراسة حول العالم": نافذة WebView كاملة بدون أي شريط متصفح أو زر مشاركة. */
public class MainActivity extends Activity {
    static final String HOME = "https://bassim32.github.io/study-world/";
    static final String HOST = "bassim32.github.io";
    WebView web;
    ValueCallback<Uri[]> fileCb;
    PermissionRequest pendingWeb;
    GeolocationPermissions.Callback pendingGeo; String pendingGeoOrigin;
    SpeechRecognizer sr; boolean srCont = false, srRunning = false; String srLang = "ar-IQ";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false); s.setGeolocationEnabled(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(true);
        s.setUserAgentString(s.getUserAgentString().replace("; wv", "") + " StudyApp/2.0");
        CookieManager.getInstance().setAcceptCookie(true);
        web.addJavascriptInterface(new Bridge(), "AndroidSR");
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
                if (h.equals(HOST) || h.endsWith(".firebaseapp.com") || h.equals("meet.jit.si")) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception e) {}
                return true;
            }
            @Override public void onPageStarted(WebView v, String url, android.graphics.Bitmap f) { v.evaluateJavascript(POLYFILL, null); }
            @Override public void onPageFinished(WebView v, String url) { v.evaluateJavascript(POLYFILL, null); }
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
    @Override public void onBackPressed() { if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); web.saveState(b); }
    @Override protected void onDestroy() { if (sr != null) sr.destroy(); super.onDestroy(); }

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

    static final String POLYFILL = "(function(){if(window.__srPoly||window.SpeechRecognition||window.webkitSpeechRecognition||!window.AndroidSR)return;window.__srPoly=1;" +
        "var cur=null;window.__srEvt=function(t,a,b){if(!cur)return;var c=cur;if(t==='start'){c.onstart&&c.onstart({})}" +
        "else if(t==='result'){var alt={transcript:a,confidence:.9};var r=[alt];r.isFinal=!!b;r.item=function(i){return this[i]};alt=r;var ev={resultIndex:0,results:[r]};ev.results.item=function(i){return this[i]};c.onresult&&c.onresult(ev)}" +
        "else if(t==='error'){c.onerror&&c.onerror({error:a})}else if(t==='end'){cur=null;c.onend&&c.onend({})}};" +
        "function SR(){this.lang='ar-IQ';this.continuous=false;this.interimResults=false}" +
        "SR.prototype.start=function(){cur=this;AndroidSR.start(this.lang||'ar-IQ',!!this.continuous)};" +
        "SR.prototype.stop=function(){AndroidSR.stop()};SR.prototype.abort=function(){AndroidSR.stop()};" +
        "window.SpeechRecognition=SR;window.webkitSpeechRecognition=SR})();";
}
