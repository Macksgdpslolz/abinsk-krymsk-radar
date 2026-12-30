package ru.abinsk.krymsk.radar;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Toast;
import com.getcapacitor.BridgeActivity;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.ref.WeakReference;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Enumeration;

public class MainActivity extends BridgeActivity {
    private static final String HOT_PREFS = "radar_hot_update_prefs";
    private static final String KEY_JUST_UPDATED = "just_updated";
    private static final String KEY_LIVE_VER = "live_version_name";
    private static final int MIN_HTML_BYTES = 50000;

    private static WeakReference<WebView> sWebViewRef = new WeakReference<>(null);
    private boolean mJsInterfaceAdded = false;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(RadarBgPlugin.class);
        super.onCreate(savedInstanceState);
        // Если есть сохранённый live_index.html — загружаем его с сохранением origin https://localhost и всех прав Capacitor!
        applySavedLiveUpdateOnStart();
        captureWebView();
    }

    private File getLiveDir() {
        return new File(getFilesDir(), "live_public");
    }

    private File getLiveIndexFile() {
        return new File(getFilesDir(), "live_index.html");
    }

    private File getLivePublicIndexFile() {
        return new File(getLiveDir(), "index.html");
    }

    private boolean isValidLiveFile(File f) {
        return f != null && f.exists() && f.isFile() && f.length() >= MIN_HTML_BYTES;
    }

    private void applySavedLiveUpdateOnStart() {
        try {
            File pubIdx = getLivePublicIndexFile();
            if (isValidLiveFile(pubIdx) && getBridge() != null) {
                getBridge().setServerBasePath(getLiveDir().getAbsolutePath());
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onResume() {
        super.onResume();
        captureWebView();
        WebView wv = sWebViewRef.get();
        if (wv != null) {
            try {
                wv.resumeTimers();
            } catch (Exception ignored) {}
        }
        pingWebViewPoll();
    }

    @Override
    public void onPause() {
        super.onPause();
        if (RadarForegroundService.isRunning() || FloatingRadarService.isRunning()) {
            WebView wv = sWebViewRef.get();
            if (wv != null) {
                try {
                    wv.resumeTimers();
                } catch (Exception ignored) {}
            }
        }
    }

    private void captureWebView() {
        try {
            if (getBridge() != null && getBridge().getWebView() != null) {
                WebView wv = getBridge().getWebView();
                try {
                    wv.getSettings().setCacheMode(WebSettings.LOAD_DEFAULT);
                } catch (Exception ignored) {}
                sWebViewRef = new WeakReference<>(wv);
                if (!mJsInterfaceAdded) {
                    wv.addJavascriptInterface(new AndroidNativeBridge(), "AndroidNative");
                    mJsInterfaceAdded = true;
                }
            }
        } catch (Exception ignored) {}
    }

    public static void pingWebViewPoll() {
        final WebView wv = sWebViewRef.get();
        if (wv == null) return;
        wv.post(() -> {
            try {
                wv.resumeTimers();
                wv.evaluateJavascript("window.triggerPollNow && window.triggerPollNow()", null);
            } catch (Exception ignored) {}
        });
    }

    public class AndroidNativeBridge {
        @JavascriptInterface
        public void updateStatus(final String json) {
            if (json == null || json.isEmpty()) return;
            RadarStatusStore.save(getApplicationContext(), json);
            FloatingRadarService.refreshIfRunning(getApplicationContext());
            RadarAppWidgetProvider.updateAllWidgets(getApplicationContext());
        }

        @JavascriptInterface
        public boolean canDrawOverlays() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                return Settings.canDrawOverlays(getApplicationContext());
            }
            return true;
        }

        @JavascriptInterface
        public boolean isFloatingRunning() {
            return FloatingRadarService.isRunning();
        }

        @JavascriptInterface
        public boolean hasLiveUpdate() {
            return isValidLiveFile(getLivePublicIndexFile());
        }

        @JavascriptInterface
        public String consumeJustUpdatedVersion() {
            SharedPreferences sp = getSharedPreferences(HOT_PREFS, Context.MODE_PRIVATE);
            if (!sp.getBoolean(KEY_JUST_UPDATED, false)) return "";
            String v = sp.getString(KEY_LIVE_VER, "");
            sp.edit().putBoolean(KEY_JUST_UPDATED, false).apply();
            return v == null ? "" : v;
        }

        @JavascriptInterface
        public boolean saveAndApplyHotUpdate(final String htmlContent) {
            return saveAndApplyHotUpdateWithVersion(htmlContent, "");
        }

        @JavascriptInterface
        public boolean saveAndApplyHotUpdateWithVersion(final String htmlContent, final String versionName) {
            try {
                if (htmlContent == null) return false;
                byte[] bytes = htmlContent.getBytes(StandardCharsets.UTF_8);
                if (bytes.length < MIN_HTML_BYTES) return false;
                if (!htmlContent.contains("<html") || !htmlContent.contains("</html>") || !htmlContent.contains("APP_VERSION")) {
                    return false;
                }

                // 1) Сохраняем копию в getFilesDir()/live_index.html
                File rawIdx = getLiveIndexFile();
                try (FileOutputStream fos = new FileOutputStream(rawIdx, false)) {
                    fos.write(bytes);
                    fos.flush();
                }

                // 2) Сохраняем в getFilesDir()/live_public/index.html для Capacitor setServerBasePath (origin https://localhost!)
                File dir = getLiveDir();
                if (!dir.exists() && !dir.mkdirs()) return false;
                File pubIdx = getLivePublicIndexFile();
                File tmpIdx = new File(dir, "index.html.tmp");
                try (FileOutputStream fos = new FileOutputStream(tmpIdx, false)) {
                    fos.write(bytes);
                    fos.flush();
                }
                if (pubIdx.exists()) pubIdx.delete();
                if (!tmpIdx.renameTo(pubIdx)) {
                    try (FileOutputStream fos = new FileOutputStream(pubIdx, false)) {
                        fos.write(bytes);
                        fos.flush();
                    }
                    tmpIdx.delete();
                }

                SharedPreferences sp = getSharedPreferences(HOT_PREFS, Context.MODE_PRIVATE);
                sp.edit()
                        .putBoolean(KEY_JUST_UPDATED, true)
                        .putString(KEY_LIVE_VER, versionName == null ? "" : versionName)
                        .apply();

                runOnUiThread(() -> {
                    try {
                        if (getBridge() != null) {
                            getBridge().setServerBasePath(dir.getAbsolutePath());
                        }
                    } catch (Exception e) {
                        Toast.makeText(getApplicationContext(), "Ошибка перезагрузки live-версии: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                });
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public void resetToBaseApk() {
            try {
                File rawIdx = getLiveIndexFile();
                if (rawIdx.exists()) rawIdx.delete();
                File pubIdx = getLivePublicIndexFile();
                if (pubIdx.exists()) pubIdx.delete();
                SharedPreferences sp = getSharedPreferences(HOT_PREFS, Context.MODE_PRIVATE);
                sp.edit().clear().apply();

                runOnUiThread(() -> {
                    try {
                        Toast.makeText(getApplicationContext(), "Сброс к базовой версии APK...", Toast.LENGTH_SHORT).show();
                        if (getBridge() != null) {
                            getBridge().setServerAssetPath("public");
                        }
                    } catch (Exception e) {
                        Toast.makeText(getApplicationContext(), "Ошибка сброса: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                });
            } catch (Exception ignored) {}
        }

        @JavascriptInterface
        public boolean isVpnActive() {
            try {
                ConnectivityManager cm = (ConnectivityManager) getApplicationContext().getSystemService(Context.CONNECTIVITY_SERVICE);
                if (cm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    Network active = cm.getActiveNetwork();
                    if (active != null) {
                        NetworkCapabilities caps = cm.getNetworkCapabilities(active);
                        if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                            return true;
                        }
                    }
                    // Also check all connected networks in case active network isn't flagged directly
                    for (Network net : cm.getAllNetworks()) {
                        NetworkCapabilities caps = cm.getNetworkCapabilities(net);
                        if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                            return true;
                        }
                    }
                }
            } catch (Exception ignored) {}
            try {
                Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
                if (ifaces != null) {
                    for (NetworkInterface ni : Collections.list(ifaces)) {
                        if (ni == null || !ni.isUp()) continue;
                        String name = ni.getName();
                        if (name != null) {
                            String low = name.toLowerCase();
                            if (low.startsWith("tun") || low.startsWith("ppp") || low.startsWith("wg")) {
                                return true;
                            }
                        }
                    }
                }
            } catch (Exception ignored) {}
            return false;
        }

        @JavascriptInterface
        public void openVpnSettings() {
            runOnUiThread(() -> {
                try {
                    Intent i = new Intent(Settings.ACTION_VPN_SETTINGS);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                } catch (Exception e) {
                    try {
                        Intent fallback = new Intent(Settings.ACTION_WIRELESS_SETTINGS);
                        fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(fallback);
                    } catch (Exception ignored) {}
                }
            });
        }

        @JavascriptInterface
        public void toggleFloatingWindow() {
            runOnUiThread(() -> {
                if (FloatingRadarService.isRunning()) {
                    Intent stop = new Intent(getApplicationContext(), FloatingRadarService.class);
                    stop.setAction(FloatingRadarService.ACTION_STOP);
                    stopService(stop);
                    Toast.makeText(getApplicationContext(), "Мини-окно закрыто", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(getApplicationContext())) {
                    Toast.makeText(getApplicationContext(), "Разрешите отображение «Поверх других окон» и нажмите снова", Toast.LENGTH_LONG).show();
                    Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName()));
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);
                    return;
                }
                Intent start = new Intent(getApplicationContext(), FloatingRadarService.class);
                start.setAction(FloatingRadarService.ACTION_START);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(start);
                } else {
                    startService(start);
                }
                Toast.makeText(getApplicationContext(), "Мини-окно запущено поверх окон", Toast.LENGTH_SHORT).show();
            });
        }
    }
}
