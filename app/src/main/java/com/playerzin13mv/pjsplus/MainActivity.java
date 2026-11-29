package com.playerzin13mv.pjsplus;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;

public class MainActivity extends Activity {

    private static final int REQ_VIEWER = 1001;
    private static final int REQ_HOME = 1002;
    private static final String HOST = "appassets.androidplatform.net";
    private static final String BASE = "https://" + HOST;
    private static final String HOME = BASE + "/assets/home.html";
    private static final String VIEWER = BASE + "/assets/pdfjs/web/viewer.html?file=";

    private WebView web;
    private ValueCallback<Uri[]> filePathCallback;

    private class Bridge {
        @JavascriptInterface
        public void pickPdf() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    openPicker(REQ_HOME);
                }
            });
        }
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        web = new WebView(this);
        web.setKeepScreenOn(true);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        WebView.setWebContentsDebuggingEnabled(true);
        web.addJavascriptInterface(new Bridge(), "Android");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                if (!HOST.equals(u.getHost())) return null;
                String path = u.getPath();
                if (path == null) return notFound();
                try {
                    InputStream in;
                    String name;
                    if (path.startsWith("/assets/")) {
                        name = path.substring(8);
                        in = getAssets().open(name);
                    } else if (path.equals("/cache/open.pdf")) {
                        name = "open.pdf";
                        in = new FileInputStream(new File(getCacheDir(), "open.pdf"));
                    } else {
                        return notFound();
                    }
                    String mime = mimeOf(name);
                    String enc = mime.startsWith("text/") || mime.equals("application/json") ? "utf-8" : null;
                    return new WebResourceResponse(mime, enc, in);
                } catch (IOException e) {
                    return notFound();
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView w, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = cb;
                try {
                    startActivityForResult(pickerIntent(), REQ_VIEWER);
                } catch (Exception e) {
                    filePathCallback = null;
                    return false;
                }
                return true;
            }
        });

        handleIntent(getIntent());
    }

    private Intent pickerIntent() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/pdf");
        return Intent.createChooser(i, "Abrir PDF");
    }

    private void openPicker(int req) {
        try {
            startActivityForResult(pickerIntent(), req);
        } catch (Exception e) {
            // sem seletor de arquivos
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent in) {
        if (in != null && Intent.ACTION_VIEW.equals(in.getAction()) && in.getData() != null) {
            openPdf(in.getData());
        } else {
            web.loadUrl(HOME);
        }
    }

    // copia o PDF escolhido pro cache e abre no visualizador
    private void openPdf(final Uri uri) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                try {
                    InputStream is = getContentResolver().openInputStream(uri);
                    OutputStream os = new FileOutputStream(new File(getCacheDir(), "open.pdf"));
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
                    os.close();
                    is.close();
                    ok = true;
                } catch (Exception e) {
                    // falhou ao copiar
                }
                final boolean done = ok;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (done) {
                            web.loadUrl(VIEWER + Uri.encode("/cache/open.pdf?t=" + System.currentTimeMillis()));
                        } else {
                            web.loadUrl(HOME);
                        }
                    }
                });
            }
        }).start();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_VIEWER && filePathCallback != null) {
            Uri[] r = null;
            if (res == RESULT_OK && data != null && data.getData() != null) {
                r = new Uri[]{data.getData()};
            }
            filePathCallback.onReceiveValue(r);
            filePathCallback = null;
            return;
        }
        if (req == REQ_HOME) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                openPdf(data.getData());
            }
            return;
        }
        super.onActivityResult(req, res, data);
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (web != null) web.destroy();
        super.onDestroy();
    }

    private static WebResourceResponse notFound() {
        Map<String, String> h = new HashMap<>();
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", h,
                new ByteArrayInputStream(new byte[0]));
    }

    private static String mimeOf(String n) {
        String l = n.toLowerCase();
        if (l.endsWith(".html")) return "text/html";
        if (l.endsWith(".js") || l.endsWith(".mjs")) return "text/javascript";
        if (l.endsWith(".css")) return "text/css";
        if (l.endsWith(".json")) return "application/json";
        if (l.endsWith(".pdf")) return "application/pdf";
        if (l.endsWith(".svg")) return "image/svg+xml";
        if (l.endsWith(".png")) return "image/png";
        if (l.endsWith(".gif")) return "image/gif";
        if (l.endsWith(".wasm")) return "application/wasm";
        if (l.endsWith(".ftl") || l.endsWith(".properties")) return "text/plain";
        return "application/octet-stream";
    }
}
