package com.grit.app;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;

/**
 * Floating focus line: a slim green progress pill drawn over other apps while a GRIT timer is
 * active. The user can drag it anywhere; its position is remembered. Reads timer state only,
 * never writes timer or blocker state.
 */
public class NotchRingService extends Service {
    private static final String CHANNEL="grit_notch_progress";
    private static final String KEY_X="pill_x_frac", KEY_Y="pill_y_px";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private Context ui; // window context on Android 11+, so WindowManager/ViewConfiguration calls are valid
    private LineView view;
    private WindowManager.LayoutParams params;
    private double target, base;
    private long anchor;
    private boolean running, complete;
    private final Runnable tick = new Runnable() {
        public void run() {
            if (!Settings.canDrawOverlays(NotchRingService.this) || !prefs().getBoolean("enabled",false)) { stopSelf(); return; }
            double elapsed=base+(running?Math.max(0,SystemClock.elapsedRealtime()-anchor)/1000d:0d);
            float progress=(float)Math.max(0,Math.min(1,elapsed/target));
            if (view!=null) { view.progress=progress; view.running=running; view.invalidate(); }
            if (progress>=1f) { complete=true; handler.postDelayed(()->stopSelf(),1500); return; }
            handler.postDelayed(this,running?500:1000);
        }
    };
    private SharedPreferences prefs(){ return getSharedPreferences(NotchRingPlugin.PREFS,0); }
    @Override public void onCreate() {
        super.onCreate(); ui=this;
        if(Build.VERSION.SDK_INT>=30){
            Display d=((android.hardware.display.DisplayManager)getSystemService(DISPLAY_SERVICE)).getDisplay(Display.DEFAULT_DISPLAY);
            if(d!=null){ try{ ui=createDisplayContext(d).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,null); }catch(RuntimeException ignored){ ui=this; } }
        }
        wm=(WindowManager)ui.getSystemService(WINDOW_SERVICE);
    }
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i,int flags,int id) {
        NotificationManager nm=getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT>=26) nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Focus pill",NotificationManager.IMPORTANCE_LOW));
        Intent launch=getPackageManager().getLaunchIntentForPackage(getPackageName());
        Notification.Builder builder=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this);
        builder.setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle("Focus pill").setContentText("Your focus progress line is showing. Drag it to move it.").setOngoing(true).setShowWhen(false);
        if(launch!=null) builder.setContentIntent(PendingIntent.getActivity(this,0,launch,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
        startForeground(7021,builder.build());
        if(i==null || !Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY; }
        target=i.getDoubleExtra("target",0); base=i.getDoubleExtra("base",0); running="running".equals(i.getStringExtra("status")); complete=false;
        if(target<=0 || !Double.isFinite(target) || !Double.isFinite(base)) { stopSelf(); return START_NOT_STICKY; }
        if(running) base+=Math.max(0,System.currentTimeMillis()-i.getLongExtra("epoch",System.currentTimeMillis()))/1000d;
        anchor=SystemClock.elapsedRealtime();
        handler.removeCallbacksAndMessages(null);
        if(view==null) attach(); // keep the existing window (and any drag in progress) on re-sync
        tick.run(); return START_NOT_STICKY;
    }
    private int dp(float d){return Math.round(d*getResources().getDisplayMetrics().density);}
    private Point screen(){
        if(Build.VERSION.SDK_INT>=30){ try{ Rect b=wm.getMaximumWindowMetrics().getBounds(); return new Point(b.width(),b.height()); }catch(RuntimeException ignored){} }
        Point p=new Point(); wm.getDefaultDisplay().getRealSize(p); return p;
    }
    /** Bottom edge of the top camera cutout, used only for the default position. */
    private int cutoutBottom(){
        if(Build.VERSION.SDK_INT<29) return 0;
        Display d=((android.hardware.display.DisplayManager)getSystemService(DISPLAY_SERVICE)).getDisplay(Display.DEFAULT_DISPLAY);
        DisplayCutout c=d==null?null:d.getCutout();
        if(c==null) return 0;
        int bottom=0;
        for(Rect r:c.getBoundingRects()) if(r.top<=dp(40) && r.height()<=dp(80)) bottom=Math.max(bottom,r.bottom);
        return bottom;
    }
    private void attach(){
        int w=dp(132)+2*dp(10), h=dp(24); // 4dp line inside a 24dp transparent grab area
        // Only this small window takes touches (to drag the line); everything else passes through.
        params=new WindowManager.LayoutParams(w,h,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT);
        params.gravity=Gravity.TOP|Gravity.LEFT;
        if(Build.VERSION.SDK_INT>=30) params.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        else if(Build.VERSION.SDK_INT>=28) params.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        if(Build.VERSION.SDK_INT>=30) {params.setFitInsetsTypes(0); params.setFitInsetsSides(0);}
        placeFromPrefs();
        view=new LineView(ui);
        try{wm.addView(view,params);}catch(RuntimeException ex){view=null;}
    }
    /** Restores the saved position (x as a fraction of screen width so it survives rotation). */
    private void placeFromPrefs(){
        Point s=screen(); SharedPreferences p=prefs();
        float xf=p.getFloat(KEY_X,0.5f);
        int y=p.getInt(KEY_Y,Math.max(cutoutBottom(),dp(24))+dp(2));
        params.x=Math.round(xf*s.x-params.width/2f); params.y=y; clamp();
    }
    private void clamp(){
        Point s=screen();
        params.x=Math.max(0,Math.min(params.x,s.x-params.width));
        params.y=Math.max(0,Math.min(params.y,s.y-params.height));
    }
    private void savePosition(){
        Point s=screen();
        prefs().edit().putFloat(KEY_X,(params.x+params.width/2f)/Math.max(1,s.x)).putInt(KEY_Y,params.y).apply();
    }
    private void detach(){ if(view!=null){try{wm.removeViewImmediate(view);}catch(RuntimeException ignored){}view=null;} }
    @Override public void onConfigurationChanged(Configuration c){
        super.onConfigurationChanged(c);
        if(view!=null && params!=null){ placeFromPrefs(); try{wm.updateViewLayout(view,params);}catch(RuntimeException ignored){} }
    }
    @Override public void onDestroy(){handler.removeCallbacksAndMessages(null);detach();stopForeground(true);super.onDestroy();}

    /** Slim rounded line: dark track, green fill for progress. Drag to move. */
    private class LineView extends View {
        private static final int GREEN=0xff22C55E, GREEN_PAUSED=0xff86EFAC;
        final Paint track=new Paint(Paint.ANTI_ALIAS_FLAG), fill=new Paint(Paint.ANTI_ALIAS_FLAG), glow=new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF line=new RectF(), done=new RectF();
        final int touchSlop;
        float progress; boolean running;
        private float downRawX, downRawY; private int startX, startY; private boolean dragging;
        LineView(Context c){
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            touchSlop=ViewConfiguration.get(c).getScaledTouchSlop();
            track.setColor(0x9918201B);
            glow.setStyle(Paint.Style.STROKE);glow.setStrokeWidth(dp(1));glow.setColor(0x5522C55E);
        }
        @Override protected void onSizeChanged(int w,int h,int ow,int oh){
            super.onSizeChanged(w,h,ow,oh);
            float thick=dp(4), pad=dp(10);
            line.set(pad,(h-thick)/2f,w-pad,(h+thick)/2f);
        }
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);
            float r=line.height()/2f, p=Math.max(0f,Math.min(1f,progress));
            float scale=dragging?1.15f:1f; // slight lift while dragging
            c.save(); c.scale(1f,scale,line.centerX(),line.centerY());
            c.drawRoundRect(line,r,r,track);
            c.drawRoundRect(line,r,r,glow);
            if(p>0f){
                fill.setColor(running||p>=1f?GREEN:GREEN_PAUSED);
                // Keep at least a dot visible so a fresh session still reads as progress.
                float right=Math.max(line.left+line.height(),line.left+line.width()*p);
                done.set(line.left,line.top,right,line.bottom);
                c.drawRoundRect(done,r,r,fill);
            }
            c.restore();
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    downRawX=e.getRawX(); downRawY=e.getRawY(); startX=params.x; startY=params.y; dragging=false; return true;
                case MotionEvent.ACTION_MOVE:
                    float dx=e.getRawX()-downRawX, dy=e.getRawY()-downRawY;
                    if(!dragging && Math.hypot(dx,dy)>touchSlop){ dragging=true; invalidate(); }
                    if(dragging){
                        params.x=startX+Math.round(dx); params.y=startY+Math.round(dy); clamp();
                        try{wm.updateViewLayout(this,params);}catch(RuntimeException ignored){}
                    }
                    return true;
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                    if(dragging){ dragging=false; savePosition(); invalidate(); }
                    return true;
            }
            return super.onTouchEvent(e);
        }
    }
}
