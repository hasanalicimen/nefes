package io.github.hasanalicimen.nefes;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.FrameLayout;

/** Uygulamanın içindeki index.html'i gösterir; internete çıkmaz. */
public class MainActivity extends Activity {
    private static final int REQUEST_NOTIFY = 1;
    private WebView web;
    private FrameLayout root;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        WalkService.createChannels(this);

        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.addJavascriptInterface(new Bridge(), "NefesAndroid");

        root = new FrameLayout(this);
        root.addView(web);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets i = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
            } else {
                v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        setContentView(root);
        applyDark(false);
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onDestroy() {
        root.removeView(web);
        web.destroy();
        super.onDestroy();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else moveTaskToBack(true);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (code == REQUEST_NOTIFY) reportNotifyPermission();
    }

    private void reportNotifyPermission() {
        web.evaluateJavascript("window.onNotifyPermission && onNotifyPermission("
                + WalkService.canNotify(this) + ")", null);
    }

    @SuppressWarnings("deprecation")
    private void applyDark(boolean dark) {
        int color = Color.parseColor(dark ? "#1a1a1a" : "#f8fafc");
        root.setBackgroundColor(color);
        web.setBackgroundColor(color);
        getWindow().setStatusBarColor(color);
        getWindow().setNavigationBarColor(color);
        getWindow().getDecorView().setSystemUiVisibility(dark ? 0
                : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }

    /** index.html'in çağırdığı işlevler. */
    private class Bridge {
        @JavascriptInterface public long phaseMs() { return WalkService.PHASE_MS; }
        @JavascriptInterface public String state() { return WalkService.stateJson(); }
        @JavascriptInterface public void pause() { WalkService.pause(getApplicationContext()); }
        @JavascriptInterface public void reset() { WalkService.reset(getApplicationContext()); }
        @JavascriptInterface public void setNotify(boolean on) { WalkService.notifyBand = on; }
        @JavascriptInterface public boolean canNotify() { return WalkService.canNotify(MainActivity.this); }
        @JavascriptInterface public void setDark(boolean dark) { runOnUiThread(() -> applyDark(dark)); }

        @JavascriptInterface
        public void start(double elapsed, int sets, boolean notify) {
            WalkService.start(getApplicationContext(), (long) elapsed, sets, notify);
        }

        @JavascriptInterface
        public void notify(String title, String body) {
            WalkService.postAlert(getApplicationContext(), title, body);
        }

        @JavascriptInterface
        public void requestNotify() {
            runOnUiThread(() -> {
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFY);
                } else {
                    reportNotifyPermission();
                }
            });
        }
    }
}
