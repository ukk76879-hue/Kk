package com.grit.app;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import java.util.List;

/** Independent, non-interactive display of the existing timer. No blocker or timer writes. */
public class NotchRingService extends Service {
    private static final String CHANNEL="grit_notch_progress";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private RingView view;
    private WindowManager.LayoutParams params;
    private double target, base;
    private long anchor;
    private boolean running, complete;
    private final Runnable tick = new Runnable() {
        public void run() {
            if (!Settings.canDrawOverlays(NotchRingService.this) || !getSharedPreferences(NotchRingPlugin.PREFS,0).getBoolean("enabled",false)) { stopSelf(); return; }
            double elapsed=base+(running?Math.max(0,SystemClock.elapsedRealtime()-anchor)/1000d:0d);
            float progress=(float)Math.max(0,Math.min(1,elapsed/target));
            if (view!=null) { view.progress=progress; view.running=running; view.invalidate(); }
            if (progress>=1f) { complete=true; handler.postDelayed(()->stopSelf(),1200); return; }
            handler.postDelayed(this,running?250:1000);
        }
    };
    @Override public void onCreate() { super.onCreate(); wm=(WindowManager)getSystemService(WINDOW_SERVICE); }
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i,int flags,int id) {
        NotificationManager nm=getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT>=26) nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Focus progress ring",NotificationManager.IMPORTANCE_LOW));
        Intent launch=getPackageManager().getLaunchIntentForPackage(getPackageName());
        Notification.Builder builder=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this);
        builder.setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle("Focus progress ring").setContentText("Your focus timer is visible around the camera.").setOngoing(true).setShowWhen(false);
        if(launch!=null) builder.setContentIntent(PendingIntent.getActivity(this,0,launch,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
        startForeground(7021,builder.build());
        if(i==null || !Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY; }
        target=i.getDoubleExtra("target",0); base=i.getDoubleExtra("base",0); running="running".equals(i.getStringExtra("status")); complete=false;
        if(target<=0 || !Double.isFinite(target) || !Double.isFinite(base)) { stopSelf(); return START_NOT_STICKY; }
        if(running) base+=Math.max(0,System.currentTimeMillis()-i.getLongExtra("epoch",System.currentTimeMillis()))/1000d;
        anchor=SystemClock.elapsedRealtime();
        handler.removeCallbacksAndMessages(null); attach(); tick.run(); return START_NOT_STICKY;
    }
    private int dp(float d){return Math.round(d*getResources().getDisplayMetrics().density);}
    private Rect cutout(){
        if(getResources().getConfiguration().orientation!=Configuration.ORIENTATION_PORTRAIT) return null;
        DisplayCutout c=null;
        // A Service is a non-visual context: WindowMetrics insets can omit the cutout there,
        // so read it from the default Display first.
        if(Build.VERSION.SDK_INT>=29){
            Display d=((android.hardware.display.DisplayManager)getSystemService(DISPLAY_SERVICE)).getDisplay(Display.DEFAULT_DISPLAY);
            if(d!=null) c=d.getCutout();
        }
        if(c==null && Build.VERSION.SDK_INT>=30){
            try{ c=wm.getMaximumWindowMetrics().getWindowInsets().getDisplayCutout(); }catch(RuntimeException ignored){}
        }
        Rect best=null;
        if(c!=null){
            List<Rect> rects=c.getBoundingRects();
            for(Rect r:rects){ if(r.isEmpty()||r.top>dp(40)||r.width()>dp(100)||r.height()>dp(80)) continue; if(best==null||r.width()*r.height()<best.width()*best.height()) best=new Rect(r); }
        }
        if(best==null){
            // No usable cutout reported: fall back to a small ring at the top centre.
            int size=dp(22), w=getResources().getDisplayMetrics().widthPixels;
            best=new Rect((w-size)/2,dp(6),(w+size)/2,dp(6)+size);
        }
        return best;
    }
    private void attach(){
        detach(); Rect hole=cutout(); if(hole==null)return;
        int pad=dp(5), w=hole.width()+pad*2,h=hole.height()+pad*2;
        // Small, touch-through window; no full-screen touch interception.
        params=new WindowManager.LayoutParams(w,h,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT);
        params.gravity=Gravity.TOP|Gravity.LEFT;params.x=hole.left-pad;params.y=hole.top-pad;
        params.alpha=0.76f; // Below Android 12's typical maximum obscuring opacity.
        if(Build.VERSION.SDK_INT>=30) params.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        else if(Build.VERSION.SDK_INT>=28) params.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        if(Build.VERSION.SDK_INT>=30) {params.setFitInsetsTypes(0); params.setFitInsetsSides(0);}
        view=new RingView(this,pad);
        try{wm.addView(view,params);}catch(RuntimeException ex){view=null;}
    }
    private void detach(){ if(view!=null){try{wm.removeViewImmediate(view);}catch(RuntimeException ignored){}view=null;} }
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);if(!complete){attach();}}
    @Override public void onDestroy(){handler.removeCallbacksAndMessages(null);detach();stopForeground(true);super.onDestroy();}
    private static class RingView extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG); final RectF oval=new RectF(); final float pad;
        float progress;boolean running;
        RingView(Context c,float pad){super(c);this.pad=pad;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeWidth(2.4f*getResources().getDisplayMetrics().density);}
        @Override protected void onSizeChanged(int w,int h,int ow,int oh){super.onSizeChanged(w,h,ow,oh);float inset=pad*.55f;oval.set(inset,inset,w-inset,h-inset);}
        @Override protected void onDraw(Canvas c){super.onDraw(c);paint.setColor(0x558E89A8);c.drawOval(oval,paint);paint.setColor(progress>=1?0xff4ADE80:running?0xff9273FF:0xffFBBF24);if(progress>0)c.drawArc(oval,-90,360*progress,false,paint);}
    }
}
