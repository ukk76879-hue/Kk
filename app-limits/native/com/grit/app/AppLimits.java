package com.grit.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.AppOpsManager;
import android.app.KeyguardManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.telecom.TelecomManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;
import org.json.JSONObject;
import java.util.*;
import java.util.concurrent.*;
import java.lang.ref.WeakReference;

/** Local-only daily usage limits; shares the existing GRIT accessibility service. */
public final class AppLimits {
    private static final String PREF = "grit_app_limits_v1";
    private static final ScheduledExecutorService WORK = Executors.newSingleThreadScheduledExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static ScheduledFuture<?> task;
    private static volatile WeakReference<AccessibilityService> current = new WeakReference<>(null);
    private static long lastHome;
    private static String[] originalPackages;
    private static final java.util.concurrent.atomic.AtomicBoolean scanning=new java.util.concurrent.atomic.AtomicBoolean();
    private AppLimits() {}
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREF, Context.MODE_PRIVATE); }
    static synchronized JSONObject limits(Context c) {
        try { return new JSONObject(prefs(c).getString("limits", "{}")); }
        catch (Exception e) { return new JSONObject(); }
    }
    static synchronized void put(Context c, String pkg, int minutes, boolean enabled) throws Exception {
        if (!eligible(c,pkg) || minutes<1 || minutes>1440) throw new IllegalArgumentException("Choose an eligible app and a limit from 1 to 1440 minutes.");
        JSONObject all=limits(c); all.put(pkg,new JSONObject().put("minutes",minutes).put("enabled",enabled));
        if (!prefs(c).edit().putString("limits",all.toString()).commit()) throw new IllegalStateException("Could not save limit");
    }
    static synchronized void remove(Context c,String pkg) {
        JSONObject all=limits(c); all.remove(pkg); prefs(c).edit().putString("limits",all.toString()).apply();
    }
    static boolean usageAllowed(Context c) {
        AppOpsManager a=(AppOpsManager)c.getSystemService(Context.APP_OPS_SERVICE);
        return a!=null && a.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,android.os.Process.myUid(),c.getPackageName())==AppOpsManager.MODE_ALLOWED;
    }
    static boolean connected() { return current.get()!=null; }
    static boolean accessibilityEnabled(Context c) {
        String s=Settings.Secure.getString(c.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if(s==null) return false;
        for(String v:s.split(":")) { android.content.ComponentName n=android.content.ComponentName.unflattenFromString(v); if(n!=null && n.getPackageName().equals(c.getPackageName()) && n.getClassName().equals("com.grit.app.DistractionBlocker")) return true; }
        return false;
    }
    static boolean eligible(Context c,String p) {
        if(p==null || p.equals(c.getPackageName()) || p.equals("android") || p.startsWith("com.android.systemui") || p.equals("com.android.settings") || p.contains("permissioncontroller") || p.contains("packageinstaller") || p.contains("emergency")) return false;
        PackageManager pm=c.getPackageManager();
        Intent home=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        for(ResolveInfo r:pm.queryIntentActivities(home,0)) if(p.equals(r.activityInfo.packageName)) return false;
        try { TelecomManager t=(TelecomManager)c.getSystemService(Context.TELECOM_SERVICE); if(t!=null && (p.equals(t.getDefaultDialerPackage()))) return false; } catch(Exception ignored) {}
        for(ResolveInfo r:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)) if(p.equals(r.activityInfo.packageName)) return true;
        return false;
    }
    static long dayStart(Context c,long now) {
        Calendar d=Calendar.getInstance(); d.setTimeInMillis(now); d.set(Calendar.HOUR_OF_DAY,Math.max(0,Math.min(23,prefs(c).getInt("resetHour",0)))); d.set(Calendar.MINUTE,0); d.set(Calendar.SECOND,0); d.set(Calendar.MILLISECOND,0); if(d.getTimeInMillis()>now)d.add(Calendar.DAY_OF_MONTH,-1); return d.getTimeInMillis();
    }
    /** Integrate foreground intervals, excluding screen-off/locked intervals and clipping to reset boundary. */
    static Map<String,Long> usage(Context c,Set<String> packages,long now) {
        if(android.os.Build.VERSION.SDK_INT<28)throw new IllegalStateException("App limits require Android 9 or later");
        if(!usageAllowed(c)) throw new IllegalStateException("Usage access is not granted");
        long start=dayStart(c,now), from=start-86400000L;
        UsageStatsManager m=(UsageStatsManager)c.getSystemService(Context.USAGE_STATS_SERVICE);
        UsageEvents events=m.queryEvents(from,now); if(events==null) throw new IllegalStateException("Usage history unavailable");
        Map<String,Long> out=new HashMap<>(); String active=null; long previous=from; boolean screen=true, unlocked=true;
        UsageEvents.Event e=new UsageEvents.Event();
        while(events.hasNextEvent()) { events.getNextEvent(e); long ts=Math.max(previous,Math.min(now,e.getTimeStamp()));
            add(out,packages,active,screen&&unlocked,Math.max(start,previous),ts); previous=ts;
            switch(e.getEventType()) {
                case 1: active=e.getPackageName(); break; // ACTIVITY_RESUMED / MOVE_TO_FOREGROUND
                case 2: if(Objects.equals(active,e.getPackageName()))active=null; break; // ACTIVITY_PAUSED
                case 15: screen=true; break; case 16: screen=false; break;
                case 17: unlocked=false; break; case 18: unlocked=true; break;
                case 26: case 27: active=null; break; // shutdown/startup
                default: break;
            }
        }
        add(out,packages,active,screen&&unlocked,Math.max(start,previous),now); if(active!=null&&screen&&unlocked&&packages.contains(active))out.put("@active:"+active,1L); return out;
    }
    private static void add(Map<String,Long> out,Set<String> p,String a,boolean visible,long from,long to) {
        if(visible && a!=null && p.contains(a) && to>from)out.put(a,out.getOrDefault(a,0L)+to-from);
    }
    static Set<String> keys(JSONObject o) { Set<String> s=new HashSet<>(); Iterator<String> i=o.keys(); while(i.hasNext())s.add(i.next()); return s; }
    public static synchronized void attach(AccessibilityService service) {
        if(current.get()==service && task!=null && !task.isCancelled())return;
        if(task!=null)task.cancel(false); current=new WeakReference<>(service);
        AccessibilityServiceInfo info=service.getServiceInfo(); originalPackages=info==null||info.packageNames==null?null:info.packageNames.clone();
        task=WORK.scheduleWithFixedDelay(()->MAIN.post(()->{try{tick(service);}catch(Exception ignored){}}),0,3,TimeUnit.SECONDS);
    }
    public static synchronized void detach(AccessibilityService service) {
        if(current.get()!=service)return; if(task!=null)task.cancel(false); task=null; current.clear();
    }
    private static void tick(AccessibilityService s) {
        if(current.get()!=s)return;
        boolean allowed=usageAllowed(s) && android.os.Build.VERSION.SDK_INT>=28;
        // The existing service filters events to Instagram and YouTube. Extend only to selected packages.
        AccessibilityServiceInfo info=s.getServiceInfo();
        if(info!=null && originalPackages!=null){
            Set<String> union=new TreeSet<>(Arrays.asList(originalPackages));
            if(allowed){JSONObject all=limits(s);for(String name:keys(all)){JSONObject l=all.optJSONObject(name);if(l!=null&&l.optBoolean("enabled"))union.add(name);}}
            String[] desired=union.toArray(new String[0]);
            if(info.packageNames==null || !new HashSet<>(Arrays.asList(info.packageNames)).equals(union)){info.packageNames=desired;s.setServiceInfo(info);}
        }
        if(!allowed)return;
        PowerManager p=(PowerManager)s.getSystemService(Context.POWER_SERVICE); KeyguardManager k=(KeyguardManager)s.getSystemService(Context.KEYGUARD_SERVICE);
        if(p==null || !p.isInteractive() || k==null || k.isKeyguardLocked())return;
        AccessibilityNodeInfo initial=s.getRootInActiveWindow(); if(initial==null)return;
        String target=initial.getPackageName()==null?"":initial.getPackageName().toString(); initial.recycle();
        JSONObject initialLimit=limits(s).optJSONObject(target); if(initialLimit==null || !initialLimit.optBoolean("enabled"))return;
        if(!scanning.compareAndSet(false,true))return;
        WORK.execute(()->{try{
        if(!eligible(s,target))return;
        long now=System.currentTimeMillis(); Map<String,Long> used=usage(s,Collections.singleton(target),now);
        MAIN.post(()->{ try {
            if(current.get()!=s || !usageAllowed(s) || !p.isInteractive() || k.isKeyguardLocked() || dayStart(s,now)!=dayStart(s,System.currentTimeMillis()))return;
            AccessibilityNodeInfo root=s.getRootInActiveWindow(); if(root==null)return;
            String pkg=root.getPackageName()==null?"":root.getPackageName().toString(); root.recycle();
            JSONObject l=limits(s).optJSONObject(pkg); if(!target.equals(pkg)||l==null||!l.optBoolean("enabled")||!used.containsKey("@active:"+pkg))return;
            long limit=l.optInt("minutes",0)*60000L; if(limit<=0)return; long remaining=limit-used.getOrDefault(pkg,0L);
            if(remaining<=0){ if(SystemClock.elapsedRealtime()-lastHome>1500 || lastHome==0){lastHome=SystemClock.elapsedRealtime(); if(s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME))Toast.makeText(s,"GRIT · Daily app limit reached. Keep your promise.",Toast.LENGTH_SHORT).show();} }
            else if(remaining<=300000L){String key="warnDay:"+pkg; long day=dayStart(s,now); if(prefs(s).getLong(key,Long.MIN_VALUE)!=day){prefs(s).edit().putLong(key,day).apply();Toast.makeText(s,"GRIT · Less than 5 minutes remaining",Toast.LENGTH_SHORT).show();} }
        }catch(Exception ignored){} });
        }catch(Exception ignored){}finally{scanning.set(false);}});
    }
}
