package ru.abinsk.krymsk.radar;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "RadarBg")
public class RadarBgPlugin extends Plugin {

    @PluginMethod
    public void startForeground(PluginCall call) {
        try {
            Context ctx = getContext();
            Intent intent = new Intent(ctx, RadarForegroundService.class);
            intent.putExtra(RadarForegroundService.EXTRA_TITLE, call.getString("title", "РАДАР КК"));
            intent.putExtra(RadarForegroundService.EXTRA_BODY, call.getString("body", "\uD83D\uDEF0 Радар активен в фоне • Пинг 18с"));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent);
            } else {
                ctx.startService(intent);
            }

            boolean autoBattery = call.getBoolean("autoRequestBattery", false);
            boolean requestedBattery = false;
            if (autoBattery && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
                String pkg = ctx.getPackageName();
                if (pm != null && !pm.isIgnoringBatteryOptimizations(pkg)) {
                    try {
                        Intent bIntent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                        bIntent.setData(Uri.parse("package:" + pkg));
                        bIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        ctx.startActivity(bIntent);
                        requestedBattery = true;
                    } catch (Exception ignored) {}
                }
            }

            JSObject ret = new JSObject();
            ret.put("started", true);
            ret.put("requestedBattery", requestedBattery);
            call.resolve(ret);
        } catch (Exception e) {
            call.reject("startForeground failed: " + e.getMessage());
        }
    }

    @PluginMethod
    public void stopForeground(PluginCall call) {
        try {
            Context ctx = getContext();
            Intent intent = new Intent(ctx, RadarForegroundService.class);
            ctx.stopService(intent);
            JSObject ret = new JSObject();
            ret.put("stopped", true);
            call.resolve(ret);
        } catch (Exception e) {
            call.reject("stopForeground failed: " + e.getMessage());
        }
    }

    @PluginMethod
    public void requestIgnoreBattery(PluginCall call) {
        try {
            Context ctx = getContext();
            JSObject ret = new JSObject();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
                String pkg = ctx.getPackageName();
                if (pm != null && pm.isIgnoringBatteryOptimizations(pkg)) {
                    ret.put("alreadyIgnoring", true);
                    call.resolve(ret);
                    return;
                }
                Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                intent.setData(Uri.parse("package:" + pkg));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(intent);
                ret.put("alreadyIgnoring", false);
                ret.put("requested", true);
            } else {
                ret.put("alreadyIgnoring", true);
            }
            call.resolve(ret);
        } catch (Exception e) {
            call.reject("requestIgnoreBattery failed: " + e.getMessage());
        }
    }
}
