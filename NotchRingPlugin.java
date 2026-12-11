package com.grit.app;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name="NotchRing")
public class NotchRingPlugin extends Plugin {
    static final String PREFS = "grit_notch_ring";
    private boolean enabled() { return getContext().getSharedPreferences(PREFS, 0).getBoolean("enabled", false); }
    private JSObject state() {
        JSObject out = new JSObject();
        out.put("enabled", enabled()); out.put("permission", Settings.canDrawOverlays(getContext()));
        return out;
    }
    private static Double num(PluginCall call, String key) {
        Object v = call.getData().opt(key);
        return v instanceof Number ? ((Number) v).doubleValue() : null;
    }
    @PluginMethod public void getState(PluginCall call) { call.resolve(state()); }
    @PluginMethod public void setEnabled(PluginCall call) {
        Context c = getContext(); boolean on = Boolean.TRUE.equals(call.getBoolean("enabled"));
        c.getSharedPreferences(PREFS,0).edit().putBoolean("enabled",on).apply();
        if (!on) c.stopService(new Intent(c, NotchRingService.class));
        else if (!Settings.canDrawOverlays(c)) {
            try { getActivity().startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:"+c.getPackageName()))); }
            catch (Exception ex) { call.reject("Open Android Settings and allow display over other apps."); return; }
        }
        call.resolve(state());
    }
    @PluginMethod public void sync(PluginCall call) {
        Context c = getContext();
        String status = call.getString("status", "idle");
        if (!enabled() || !Settings.canDrawOverlays(c) || !(status.equals("running") || status.equals("paused"))) {
            c.stopService(new Intent(c, NotchRingService.class)); call.resolve(); return;
        }
        // PluginCall.getDouble ignores Long values, and epoch-ms timestamps arrive as Long.
        Double target = num(call, "targetSeconds"), base = num(call, "baseSeconds"), epoch = num(call, "runStartedAt");
        if (target == null || base == null || !Double.isFinite(target) || !Double.isFinite(base) || target <= 0 || (status.equals("running") && (epoch == null || !Double.isFinite(epoch) || epoch <= 0))) {
            c.stopService(new Intent(c, NotchRingService.class)); call.reject("Invalid timer state"); return;
        }
        Intent i = new Intent(c,NotchRingService.class).putExtra("status",status).putExtra("target",target).putExtra("base",base).putExtra("epoch",epoch == null ? 0L : epoch.longValue());
        try { if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i); call.resolve(); }
        catch (Exception ex) { call.reject("Open GRIT to restart the ring.",ex); }
    }
}
