package uk.leostar.ceilingsky;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Ceiling Sky for the projector.
 *
 * Turn the projector on and this opens full screen by itself (as the home screen, or straight after start-up),
 * finds the Raspberry Pi on the home Wi-Fi without anyone typing an address, and shows its Ceiling Sky page.
 * If the Pi can't be reached it keeps looking quietly, and reconnects by itself.
 *
 * Remote: Back (or Menu) opens a small menu: reload, Ceiling Sky settings, find the Pi again, other apps,
 * projector settings.
 */
public class MainActivity extends Activity {

    private static final String PROBE = "tar1090/data/aircraft.json";   // only the Pi answers this
    private static final String[] NAMES = {"http://flightpi.local/", "http://flightpi/"};

    private WebView web;
    private TextView status;
    private SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private volatile boolean searching = false;
    private String base = null;          // e.g. http://192.168.1.155/
    private boolean pageOk = false;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = getSharedPreferences("ceilingsky", MODE_PRIVATE);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);                    // keeps Ceiling Sky's settings
        ws.setMediaPlaybackRequiresUserGesture(false);    // lets the overhead chime play without a tap
        ws.setCacheMode(WebSettings.LOAD_NO_CACHE);       // always the Pi's latest page
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) {
                if (pageOk) status.setVisibility(View.GONE);
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError err) {
                if (req.isForMainFrame()) lostPi();
            }
        });
        web.setFocusable(true);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));

        status = new TextView(this);
        status.setTextColor(Color.rgb(170, 185, 225));
        status.setTextSize(22);
        status.setGravity(Gravity.CENTER);
        status.setBackgroundColor(Color.rgb(3, 6, 16));
        status.setPadding(80, 80, 80, 80);
        root.addView(status, new FrameLayout.LayoutParams(-1, -1));

        setContentView(root);
        hideBars();

        base = prefs.getString("base", null);
        findPi();
        main.postDelayed(this::checkStillThere, 60_000);
    }

    /* ---------- finding the Pi ---------- */

    private void show(String text) {
        main.post(() -> { status.setText(text); status.setVisibility(View.VISIBLE); });
    }

    private void findPi() {
        if (searching) return;
        searching = true;
        show("✈\n\nLooking for the plane receiver…\n\nMake sure the little box by the window is plugged in.");
        bg.execute(() -> {
            String found = null;
            // 1. where it was last time
            if (base != null && answers(base, 1500)) found = base;
            // 2. its name on the network
            for (int i = 0; found == null && i < NAMES.length; i++) if (answers(NAMES[i], 1500)) found = NAMES[i];
            // 3. try every address on this Wi-Fi
            if (found == null) found = scan();
            searching = false;
            if (found != null) {
                base = found;
                prefs.edit().putString("base", found).apply();
                String url = found + "?app=1";
                main.post(() -> { pageOk = true; web.loadUrl(url); });
            } else {
                show("✈\n\nCan't find the plane receiver yet.\n\nCheck the little box by the window is plugged in and its light is on.\nTrying again…");
                main.postDelayed(this::findPi, 10_000);
            }
        });
    }

    private void lostPi() {
        pageOk = false;
        main.postDelayed(this::findPi, 3000);
    }

    /** Every minute: if the Pi has stopped answering (e.g. it got a new address), go and find it again. */
    private void checkStillThere() {
        if (!searching && base != null) {
            final String b = base;
            bg.execute(() -> {
                if (!answers(b, 3000) && !answers(b, 3000)) main.post(this::lostPi);
            });
        }
        main.postDelayed(this::checkStillThere, 60_000);
    }

    private static boolean answers(String b, int timeoutMs) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(b + PROBE).openConnection();
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            if (c.getResponseCode() != 200) return false;
            byte[] buf = new byte[256];
            int n;
            try (InputStream in = c.getInputStream()) { n = in.read(buf); }
            return n > 0 && new String(buf, 0, n).contains("\"now\"");
        } catch (Exception e) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** Ask every address on the home network (x.x.x.1 to x.x.x.254) at once; return the first that's the Pi. */
    private String scan() {
        String prefix = networkPrefix();
        if (prefix == null) return null;
        ExecutorService pool = Executors.newFixedThreadPool(48);
        AtomicReference<String> hit = new AtomicReference<>();
        for (int i = 1; i <= 254; i++) {
            final String b = "http://" + prefix + i + "/";
            pool.execute(() -> { if (hit.get() == null && answers(b, 700)) hit.compareAndSet(null, b); });
        }
        pool.shutdown();
        try { pool.awaitTermination(20, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        return hit.get();
    }

    /** "192.168.1." for a projector at 192.168.1.40 */
    private String networkPrefix() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            Network n = cm.getActiveNetwork();
            LinkProperties lp = n == null ? null : cm.getLinkProperties(n);
            if (lp == null) return null;
            for (LinkAddress la : lp.getLinkAddresses()) {
                if (la.getAddress() instanceof Inet4Address) {
                    String ip = la.getAddress().getHostAddress();
                    return ip.substring(0, ip.lastIndexOf('.') + 1);
                }
            }
        } catch (Exception ignored) { }
        return null;
    }

    /* ---------- the remote ---------- */

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_SETTINGS) {
            menu();
            return true;
        }
        return super.onKeyDown(code, e);
    }

    @Override
    public void onBackPressed() { menu(); }   // never closes by accident: it's the home screen

    private void menu() {
        String[] items = {"Reload", "Ceiling Sky settings", "Find the receiver again", "Other apps", "Projector settings", "Close menu"};
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Ceiling Sky")
            .setItems(items, (d, i) -> {
                switch (i) {
                    case 0: if (base != null) web.loadUrl(base + "?app=1"); else findPi(); break;
                    case 1: web.evaluateJavascript("typeof togglePanel==='function'&&togglePanel(true)", null); web.requestFocus(); break;
                    case 2: base = null; pageOk = false; findPi(); break;
                    case 3: otherApps(); break;
                    case 4: try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) { } break;
                    default: break;
                }
            })
            .show();
    }

    /** The projector's own apps (Netflix, YouTube…), since Ceiling Sky has replaced its home screen. */
    private void otherApps() {
        PackageManager pm = getPackageManager();
        List<ResolveInfo> all = new ArrayList<>();
        for (String cat : new String[]{Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER}) {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            for (ResolveInfo r : pm.queryIntentActivities(q, 0)) {
                if (r.activityInfo.packageName.equals(getPackageName())) continue;
                boolean dup = false;
                for (ResolveInfo o : all) if (o.activityInfo.packageName.equals(r.activityInfo.packageName)) { dup = true; break; }
                if (!dup) all.add(r);
            }
        }
        Collections.sort(all, (a, b) -> a.loadLabel(pm).toString().compareToIgnoreCase(b.loadLabel(pm).toString()));
        String[] names = new String[all.size()];
        for (int i = 0; i < names.length; i++) names[i] = all.get(i).loadLabel(pm).toString();
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Other apps")
            .setItems(names, (d, i) -> {
                ResolveInfo r = all.get(i);
                Intent go = new Intent(Intent.ACTION_MAIN)
                    .setComponent(new ComponentName(r.activityInfo.packageName, r.activityInfo.name))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try { startActivity(go); } catch (Exception ignored) { }
            })
            .show();
    }

    /* ---------- full screen ---------- */

    @SuppressWarnings("deprecation")
    private void hideBars() {
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) hideBars();
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        if (!pageOk && !searching) findPi();
    }

    @Override
    protected void onPause() {
        super.onPause();
        web.onPause();
    }

    @Override
    protected void onDestroy() {
        bg.shutdownNow();
        web.destroy();
        super.onDestroy();
    }
}
