package com.doyunigaza.debts;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.content.FileProvider;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

@CapacitorPlugin(name = "AppUpdater")
public class AppUpdaterPlugin extends Plugin {

    /** لا يُسمح بالتحميل إلا من مستودع الإصدارات الخاص بالتطبيق (يُملأ تلقائياً وقت البناء باسم الريبو). */
    private static final String ALLOWED_PREFIX = "https://github.com/__REPO_LC__/";

    private File apkFile() {
        File dir = new File(getContext().getCacheDir(), "updates");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, "update.apk");
    }

    private boolean allowed(String url) {
        return url != null && url.toLowerCase().startsWith(ALLOWED_PREFIX);
    }

    private HttpURLConnection open(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "DebtLedger-Updater");
        return c;
    }

    @PluginMethod
    public void getVersion(PluginCall call) {
        try {
            Context ctx = getContext();
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            long code = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
            JSObject r = new JSObject();
            r.put("versionCode", code);
            r.put("versionName", pi.versionName);
            call.resolve(r);
        } catch (Exception e) {
            call.reject(String.valueOf(e.getMessage()));
        }
    }

    @PluginMethod
    public void fetchText(PluginCall call) {
        final String url = call.getString("url");
        if (!allowed(url)) { call.reject("URL_NOT_ALLOWED"); return; }
        new Thread(() -> {
            HttpURLConnection c = null;
            try {
                c = open(url);
                int code = c.getResponseCode();
                if (code != 200) { call.reject("HTTP_" + code); return; }
                InputStream in = c.getInputStream();
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n, total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > 65536) { call.reject("TOO_LARGE"); return; }
                    bo.write(buf, 0, n);
                }
                JSObject r = new JSObject();
                r.put("text", bo.toString("UTF-8"));
                call.resolve(r);
            } catch (Exception e) {
                call.reject(String.valueOf(e.getMessage()));
            } finally {
                if (c != null) c.disconnect();
            }
        }).start();
    }

    @PluginMethod
    public void download(PluginCall call) {
        final String url = call.getString("url");
        if (!allowed(url)) { call.reject("URL_NOT_ALLOWED"); return; }
        new Thread(() -> {
            HttpURLConnection c = null;
            File tmp = null;
            try {
                File out = apkFile();
                tmp = new File(out.getParentFile(), "update.part");
                if (tmp.exists()) tmp.delete();
                if (out.exists()) out.delete();

                c = open(url);
                int code = c.getResponseCode();
                if (code != 200) { call.reject("HTTP_" + code); return; }
                long total = c.getContentLengthLong();

                InputStream in = c.getInputStream();
                OutputStream os = new FileOutputStream(tmp);
                byte[] buf = new byte[16384];
                int n, lastPct = -1;
                long loaded = 0;
                while ((n = in.read(buf)) > 0) {
                    os.write(buf, 0, n);
                    loaded += n;
                    int pct = total > 0 ? (int) (loaded * 100 / total) : -1;
                    if (pct != lastPct) {
                        lastPct = pct;
                        JSObject p = new JSObject();
                        p.put("percent", pct);
                        p.put("loaded", loaded);
                        p.put("total", total);
                        notifyListeners("progress", p);
                    }
                }
                os.flush();
                os.close();
                in.close();

                if (total > 0 && loaded != total) { tmp.delete(); call.reject("INCOMPLETE"); return; }

                // تحقق أن الملف APK سليم ولنفس التطبيق قبل اعتماده
                Context ctx = getContext();
                PackageInfo pi = ctx.getPackageManager().getPackageArchiveInfo(tmp.getAbsolutePath(), 0);
                if (pi == null || !ctx.getPackageName().equals(pi.packageName)) {
                    tmp.delete();
                    call.reject("BAD_APK");
                    return;
                }
                if (!tmp.renameTo(out)) { call.reject("RENAME_FAILED"); return; }
                call.resolve();
            } catch (Exception e) {
                if (tmp != null) tmp.delete();
                call.reject(String.valueOf(e.getMessage()));
            } finally {
                if (c != null) c.disconnect();
            }
        }).start();
    }

    @PluginMethod
    public void install(PluginCall call) {
        try {
            Context ctx = getContext();
            if (Build.VERSION.SDK_INT >= 26 && !ctx.getPackageManager().canRequestPackageInstalls()) {
                Intent s = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + ctx.getPackageName()));
                s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(s);
                call.reject("NEEDS_PERMISSION");
                return;
            }
            File f = apkFile();
            if (!f.exists()) { call.reject("NO_FILE"); return; }
            Uri uri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".updateprovider", f);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            call.resolve();
        } catch (Exception e) {
            call.reject(String.valueOf(e.getMessage()));
        }
    }
}
