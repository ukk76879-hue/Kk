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
    /** Returns the camera hole as a circle (left/top/right/bottom of a square), or null. */
    private RectF cutout(){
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
        RectF hole=null;
        if(c!=null){
            // Prefer the exact hole outline (Android 12+): bounding rects often extend up to the
            // screen edge or include a safety margin, which made the ring oval and off-centre.
            if(Build.VERSION.SDK_INT>=31){
                Path path=c.getCutoutPath();
                if(path!=null && !path.isEmpty()){ RectF b=new RectF(); path.computeBounds(b,true); if(usable(b)) hole=b; }
            }
            if(hole==null){
                Rect best=null;
                for(Rect r:c.getBoundingRects()){ if(r.isEmpty()||r.top>dp(40)||r.width()>dp(100)||r.height()>dp(80)) continue; if(best==null||r.width()*r.height()<best.width()*best.height()) best=new Rect(r); }
                if(best!=null){
                    // Punch-hole rects are usually as wide as the lens but extend to the top edge:
                    // use the shorter side as the diameter, anchored at the bottom of the rect.
                    float d=Math.min(best.width(),best.height());
                    hole=new RectF(best.exactCenterX()-d/2f,best.bottom-d,best.exactCenterX()+d/2f,best.bottom);
                }
            }
        }
        if(hole!=null){
            float d=Math.min(hole.width(),hole.height()), cx=hole.centerX(), cy=hole.centerY();
            return new RectF(cx-d/2f,cy-d/2f,cx+d/2f,cy+d/2f);
        }
        // No usable cutout reported: fall back to a small ring at the top centre.
        float size=dp(14), cx=getResources().getDisplayMetrics().widthPixels/2f, cy=dp(6)+size/2f;
        return new RectF(cx-size/2f,cy-size/2f,cx+size/2f,cy+size/2f);
    }
    private boolean usable(RectF b){ return b.width()>0 && b.height()>0 && b.top<=dp(40) && b.width()<=dp(100) && b.height()<=dp(80); }
    private void attach(){
        detach(); RectF hole=cutout(); if(hole==null)return;
        float stroke=dp(3), gap=dp(3.5f);
        float radius=hole.width()/2f+gap+stroke/2f;
        int size=(int)Math.ceil(2*(radius+stroke));
        float cx=hole.centerX(), cy=hole.centerY();
        // Small, touch-through square window centred on the lens; no full-screen touch interception.
        params=new WindowManager.LayoutParams(size,size,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT);
        params.gravity=Gravity.TOP|Gravity.LEFT;params.x=Math.round(cx-size/2f);params.y=Math.round(cy-size/2f);
        params.alpha=0.8f; // Android 12+ maximum opacity for touch-through overlays.
        if(Build.VERSION.SDK_INT>=30) params.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        else if(Build.VERSION.SDK_INT>=28) params.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        if(Build.VERSION.SDK_INT>=30) {params.setFitInsetsTypes(0); params.setFitInsetsSides(0);}
        view=new RingView(this,radius,stroke,(cx-size/2f)-params.x,(cy-size/2f)-params.y);
        try{wm.addView(view,params);}catch(RuntimeException ex){view=null;}
    }
    private void detach(){ if(view!=null){try{wm.removeViewImmediate(view);}catch(RuntimeException ignored){}view=null;} }
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);if(!complete){attach();}}
    @Override public void onDestroy(){handler.removeCallbacksAndMessages(null);detach();stopForeground(true);super.onDestroy();}
    private static class RingView extends View {
        final Paint track=new Paint(Paint.ANTI_ALIAS_FLAG), arc=new Paint(Paint.ANTI_ALIAS_FLAG), dot=new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF circle=new RectF(); final float radius, stroke, dx, dy;
        float progress;boolean running;
        RingView(Context c,float radius,float stroke,float dx,float dy){
            super(c);this.radius=radius;this.stroke=stroke;this.dx=dx;this.dy=dy;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            track.setStyle(Paint.Style.STROKE);track.setStrokeWidth(stroke);track.setColor(0x668E89A8);
            arc.setStyle(Paint.Style.STROKE);arc.setStrokeWidth(stroke);arc.setStrokeCap(Paint.Cap.ROUND);
            dot.setStyle(Paint.Style.FILL);
        }
        @Override protected void onSizeChanged(int w,int h,int ow,int oh){
            super.onSizeChanged(w,h,ow,oh);
            // Sub-pixel correction so the circle stays concentric with the lens after rounding.
            float cx=w/2f+dx, cy=h/2f+dy;
            circle.set(cx-radius,cy-radius,cx+radius,cy+radius);
        }
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);
            c.drawCircle(circle.centerX(),circle.centerY(),radius,track);
            int color=progress>=1?0xff4ADE80:running?0xffA78BFF:0xffFBBF24;
            arc.setColor(color);dot.setColor(color);
            float p=Math.max(0f,Math.min(1f,progress));
            if(p>=1f){ c.drawCircle(circle.centerX(),circle.centerY(),radius,arc); return; }
            // Always show where progress starts, so a fresh session is visibly a progress ring.
            float sweep=Math.max(360f*p,6f);
            c.drawArc(circle,-90,sweep,false,arc);
            double a=Math.toRadians(-90+sweep);
            c.drawCircle(circle.centerX()+(float)(radius*Math.cos(a)),circle.centerY()+(float)(radius*Math.sin(a)),stroke*0.9f,dot);
        }
    }
}
