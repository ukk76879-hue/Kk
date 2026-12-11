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
    private PillView view;
    private WindowManager.LayoutParams params;
    private double target, base;
    private long anchor;
    private boolean running, complete;
    private final Runnable tick = new Runnable() {
        public void run() {
            if (!Settings.canDrawOverlays(NotchRingService.this) || !getSharedPreferences(NotchRingPlugin.PREFS,0).getBoolean("enabled",false)) { stopSelf(); return; }
            double elapsed=base+(running?Math.max(0,SystemClock.elapsedRealtime()-anchor)/1000d:0d);
            float progress=(float)Math.max(0,Math.min(1,elapsed/target));
            if (view!=null) { view.progress=progress; view.running=running; view.remaining=Math.max(0,target-elapsed); view.invalidate(); }
            if (progress>=1f) { complete=true; handler.postDelayed(()->stopSelf(),1200); return; }
            handler.postDelayed(this,running?250:1000);
        }
    };
    @Override public void onCreate() { super.onCreate(); wm=(WindowManager)getSystemService(WINDOW_SERVICE); }
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i,int flags,int id) {
        NotificationManager nm=getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT>=26) nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Focus pill",NotificationManager.IMPORTANCE_LOW));
        Intent launch=getPackageManager().getLaunchIntentForPackage(getPackageName());
        Notification.Builder builder=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this);
        builder.setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle("Focus pill").setContentText("Your focus timer is showing at the top of the screen.").setOngoing(true).setShowWhen(false);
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
            // screen edge or include a safety margin, which put the overlay off-centre.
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
        // No usable cutout reported: fall back to the top centre.
        float size=dp(14), cx=getResources().getDisplayMetrics().widthPixels/2f, cy=dp(6)+size/2f;
        return new RectF(cx-size/2f,cy-size/2f,cx+size/2f,cy+size/2f);
    }
    private boolean usable(RectF b){ return b.width()>0 && b.height()>0 && b.top<=dp(40) && b.width()<=dp(100) && b.height()<=dp(80); }
    private void attach(){
        detach(); RectF hole=cutout(); if(hole==null)return;
        int screenW=getResources().getDisplayMetrics().widthPixels;
        // Capsule tall enough to wrap the lens, wide enough for progress + remaining time.
        int h=Math.round(Math.max(hole.height()+dp(10),dp(30)));
        int w=Math.min(screenW-dp(16),Math.max(dp(150),Math.round(hole.width())+dp(120)));
        float cx=hole.centerX(), cy=hole.centerY();
        int x=Math.round(cx-w/2f); x=Math.max(dp(8),Math.min(x,screenW-dp(8)-w));
        // Small, touch-through window; no full-screen touch interception.
        params=new WindowManager.LayoutParams(w,h,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT);
        params.gravity=Gravity.TOP|Gravity.LEFT;params.x=x;params.y=Math.max(0,Math.round(cy-h/2f));
        params.alpha=0.8f; // Android 12+ maximum opacity for touch-through overlays.
        if(Build.VERSION.SDK_INT>=30) params.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        else if(Build.VERSION.SDK_INT>=28) params.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        if(Build.VERSION.SDK_INT>=30) {params.setFitInsetsTypes(0); params.setFitInsetsSides(0);}
        // Lens centre inside the window, so content is laid out around the camera.
        view=new PillView(this,cx-params.x,hole.width()/2f+dp(4));
        try{wm.addView(view,params);view.expand();}catch(RuntimeException ex){view=null;}
    }
    private void detach(){ if(view!=null){try{wm.removeViewImmediate(view);}catch(RuntimeException ignored){}view=null;} }
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);if(!complete){attach();}}
    @Override public void onDestroy(){handler.removeCallbacksAndMessages(null);detach();stopForeground(true);super.onDestroy();}
    /** Dynamic-island style capsule: grows out from the camera, fills green as the session progresses. */
    private static class PillView extends View {
        private static final int GREEN=0xff22C55E, GREEN_DIM=0xff15803D;
        final Paint bg=new Paint(Paint.ANTI_ALIAS_FLAG), fill=new Paint(Paint.ANTI_ALIAS_FLAG),
            edge=new Paint(Paint.ANTI_ALIAS_FLAG), text=new Paint(Paint.ANTI_ALIAS_FLAG), dot=new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF pill=new RectF(); final Path clip=new Path();
        final float lensX, lensR, density;
        float progress, reveal; double remaining; boolean running;
        PillView(Context c,float lensX,float lensR){
            super(c);this.lensX=lensX;this.lensR=lensR;density=getResources().getDisplayMetrics().density;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            bg.setColor(0xff050806);
            fill.setStyle(Paint.Style.FILL);
            edge.setStyle(Paint.Style.STROKE);edge.setStrokeWidth(1.5f*density);
            text.setColor(0xffECFDF5);text.setTextSize(12.5f*density);
            text.setTypeface(Typeface.create(Typeface.DEFAULT,Typeface.BOLD));text.setFontFeatureSettings("tnum");
            dot.setStyle(Paint.Style.FILL);
        }
        /** One-off grow animation from lens size to full capsule; no continuous animation. */
        void expand(){
            android.animation.ValueAnimator a=android.animation.ValueAnimator.ofFloat(0f,1f).setDuration(420);
            a.setInterpolator(new android.view.animation.OvershootInterpolator(1.1f));
            a.addUpdateListener(v->{reveal=(float)v.getAnimatedValue();invalidate();});
            a.start();
        }
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);
            float w=getWidth(), h=getHeight(), r=h/2f;
            // Grow symmetrically from the lens, clamped to the window.
            float half=r+(Math.max(lensX,w-lensX)-r)*Math.max(0f,reveal);
            pill.set(Math.max(0,lensX-half),0,Math.min(w,lensX+half),h);
            c.drawRoundRect(pill,r,r,bg);
            float p=Math.max(0f,Math.min(1f,progress));
            int color=running||p>=1f?GREEN:GREEN_DIM;
            // Progress fill, clipped to the capsule shape.
            clip.reset();clip.addRoundRect(pill,r,r,Path.Direction.CW);
            c.save();c.clipPath(clip);
            fill.setColor((color&0x00ffffff)|0x59000000);
            c.drawRect(pill.left,0,pill.left+pill.width()*p,h,fill);
            c.restore();
            edge.setColor(color);
            float inset=edge.getStrokeWidth()/2f;
            c.drawRoundRect(pill.left+inset,inset,pill.right-inset,h-inset,r-inset,r-inset,edge);
            if(reveal<0.6f) return;
            int alpha=Math.round(255*Math.min(1f,(reveal-0.6f)/0.4f));
            text.setAlpha(alpha); dot.setColor(color); dot.setAlpha(alpha);
            // Status mark left of the lens, remaining time right of it; the lens itself stays clear.
            float cy=h/2f, markX=Math.max(pill.left+r,Math.min(lensX-lensR-6*density,(pill.left+lensX-lensR)/2f));
            if(running||p>=1f) c.drawCircle(markX,cy,3.5f*density,dot);
            else { float bw=2f*density, bh=8f*density; c.drawRect(markX-bw*1.75f,cy-bh/2,markX-bw*0.75f,cy+bh/2,dot); c.drawRect(markX+bw*0.75f,cy-bh/2,markX+bw*1.75f,cy+bh/2,dot); }
            String label=p>=1f?"Done":format(remaining);
            float tw=text.measureText(label), right=pill.right-r*0.8f, left=lensX+lensR+4*density;
            float tx=Math.max(left,right-tw);
            c.drawText(label,tx,cy-(text.descent()+text.ascent())/2f,text);
        }
        private static String format(double secs){
            long s=(long)Math.ceil(secs), hh=s/3600, mm=(s%3600)/60, ss=s%60;
            return hh>0?String.format(java.util.Locale.US,"%d:%02d:%02d",hh,mm,ss):String.format(java.util.Locale.US,"%d:%02d",mm,ss);
        }
    }
}
