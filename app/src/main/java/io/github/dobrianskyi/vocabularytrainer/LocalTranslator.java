package io.github.dobrianskyi.vocabularytrainer;

import android.webkit.*;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;

final class LocalTranslator {
    private static final String ORIGIN = "https://trainer.invalid/";
    static String translate(TrainerActivity activity, String lines) throws Exception {
        // The caller is the native app thread. Android owns the WebView on its UI thread.
        String input = new JSONArray(lines).toString();
        CompletableFuture<String> result = new CompletableFuture<>();
        WebView[] renderer = new WebView[1];
        activity.runOnUiThread(() -> {
            try {
                WebView web = new WebView(activity);
                renderer[0] = web;
                web.getSettings().setJavaScriptEnabled(true);
                web.getSettings().setAllowFileAccess(false);
                web.getSettings().setAllowContentAccess(false);
                web.getSettings().setBlockNetworkLoads(true);
                web.addJavascriptInterface(new Object() {
                    @JavascriptInterface public void done(String translated) { result.complete(translated); }
                    @JavascriptInterface public void failed(String error) { result.completeExceptionally(new IOException(error)); }
                }, "TrainerResult");
                web.setWebViewClient(new WebViewClient() {
                    @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                        String url = request.getUrl().toString();
                        if (url.startsWith(ORIGIN) && url.substring(ORIGIN.length()).matches("[a-zA-Z0-9.-]+")) {
                            String name = url.substring(ORIGIN.length());
                            String mime = name.endsWith(".js") ? "text/javascript" : name.endsWith(".html") ? "text/html" : "application/octet-stream";
                            try { return new WebResourceResponse(mime, null, activity.getAssets().open("model/" + name)); }
                            catch (IOException e) { return new WebResourceResponse("text/plain", null, 404, "Not found", java.util.Collections.emptyMap(), new ByteArrayInputStream(new byte[0])); }
                        }
                        return new WebResourceResponse("text/plain", null, new ByteArrayInputStream(new byte[0]));
                    }
                    @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
                    @Override public void onPageFinished(WebView v, String url) {
                        if ((ORIGIN + "translate.html").equals(url)) v.evaluateJavascript(
                            "Promise.resolve().then(()=>translate(" + input + ")).then(r=>TrainerResult.done(JSON.stringify(r))).catch(e=>TrainerResult.failed(String(e)))", null);
                    }
                });
                web.loadUrl(ORIGIN + "translate.html");
            } catch (RuntimeException e) { result.completeExceptionally(e); }
        });
        try { return result.get(30, TimeUnit.SECONDS); }
        finally { activity.runOnUiThread(() -> { if (renderer[0] != null) renderer[0].destroy(); }); }
    }
}
