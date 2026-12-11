package com.grit.app;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.provider.Settings;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import org.json.JSONObject;
import java.util.*;
import java.util.concurrent.*;

@CapacitorPlugin(name="AppLimits")
public class AppLimitsPlugin extends Plugin {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private interface Job { void run() throws Exception; }
    private void run(PluginCall call,Job job){worker.execute(()->{try{job.run();}catch(Exception e){call.reject(e.getMessage()==null?"App limits unavailable":e.getMessage());}});}
    private String label(Context c,String pkg){try{PackageManager p=c.getPackageManager();return p.getApplicationLabel(p.getApplicationInfo(pkg,0)).toString();}catch(Exception e){return pkg;}}
    @PluginMethod public void listApps(PluginCall call){run(call,()->{
        Context c=getContext(); Set<String> seen=new HashSet<>(); List<JSObject> rows=new ArrayList<>();
        for(ResolveInfo r:c.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)){
            String pkg=r.activityInfo.packageName; if(!seen.add(pkg)||!AppLimits.eligible(c,pkg))continue;
            JSObject row=new JSObject(); row.put("packageName",pkg); row.put("name",label(c,pkg)); rows.add(row);
        } rows.sort(Comparator.comparing(r->r.optString("name"),String.CASE_INSENSITIVE_ORDER)); JSArray a=new JSArray(); for(JSObject row:rows)a.put(row); JSObject result=new JSObject();result.put("apps",a);call.resolve(result);
    });}
    @PluginMethod public void getState(PluginCall call){run(call,()->{
        Context c=getContext(); JSONObject all=AppLimits.limits(c); long now=System.currentTimeMillis(); boolean access=AppLimits.usageAllowed(c); Map<String,Long> used=null;
        if(access)try{used=AppLimits.usage(c,AppLimits.keys(all),now);}catch(Exception ignored){}
        JSArray rows=new JSArray(); for(String pkg:AppLimits.keys(all)){JSONObject l=all.optJSONObject(pkg); if(l==null)continue;JSObject row=new JSObject();row.put("packageName",pkg);row.put("name",label(c,pkg));row.put("minutes",l.optInt("minutes"));row.put("enabled",l.optBoolean("enabled"));row.put("eligible",AppLimits.eligible(c,pkg));row.put("usedSeconds",used==null?JSONObject.NULL:used.getOrDefault(pkg,0L)/1000);rows.put(row);}
        JSObject result=new JSObject();result.put("limits",rows);result.put("usageAccess",access);result.put("usageAvailable",used!=null);result.put("accessibility",AppLimits.accessibilityEnabled(c));result.put("serviceConnected",AppLimits.connected());result.put("resetHour",AppLimits.prefs(c).getInt("resetHour",0));call.resolve(result);
    });}
    @PluginMethod public void save(PluginCall call){run(call,()->{String pkg=call.getString("packageName");Integer minutes=call.getInt("minutes");Boolean enabled=call.getBoolean("enabled",true);if(minutes==null)throw new IllegalArgumentException("Missing limit");AppLimits.put(getContext(),pkg,minutes,Boolean.TRUE.equals(enabled));call.resolve();});}
    @PluginMethod public void remove(PluginCall call){run(call,()->{String pkg=call.getString("packageName");if(pkg==null)throw new IllegalArgumentException("Missing app");AppLimits.remove(getContext(),pkg);call.resolve();});}
    @PluginMethod public void setResetHour(PluginCall call){run(call,()->{Integer hour=call.getInt("hour");if(hour==null||hour<0||hour>23)throw new IllegalArgumentException("Invalid reset hour");AppLimits.prefs(getContext()).edit().putInt("resetHour",hour).apply();call.resolve();});}
    @PluginMethod public void openPermission(PluginCall call){String kind=call.getString("kind");String action="usage".equals(kind)?Settings.ACTION_USAGE_ACCESS_SETTINGS:"accessibility".equals(kind)?Settings.ACTION_ACCESSIBILITY_SETTINGS:null;if(action==null){call.reject("Unknown permission");return;}try{getActivity().runOnUiThread(()->{try{getActivity().startActivity(new Intent(action));call.resolve();}catch(Exception e){call.reject("Open Android settings manually");}});}catch(Exception e){call.reject("Open Android settings manually");}}
    @Override protected void handleOnDestroy(){worker.shutdownNow();super.handleOnDestroy();}
}
