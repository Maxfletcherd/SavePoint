package uk.savepoint.local;

import android.app.Activity;
import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.lang.ref.WeakReference;

final class Receipt {
    static WeakReference<Activity> current=new WeakReference<>(null);
    static void show(Context app,String message){
        Activity screen=current.get();
        boolean inside=screen!=null && !screen.isFinishing() && !screen.isDestroyed();
        if(!inside && !Settings.canDrawOverlays(app)){
            Toast.makeText(app,message,Toast.LENGTH_SHORT).show();
            return;
        }
        Context c=inside?screen:app;
        float unit=c.getResources().getDisplayMetrics().density;
        TextView pill=new TextView(c);
        pill.setText("✓  "+message);pill.setTextSize(12);
        pill.setTextColor(0xffc9ffe9);pill.setShadowLayer(unit,0,1,0xb0000000);
        pill.setPadding(Math.round(12*unit),Math.round(6*unit),Math.round(12*unit),Math.round(6*unit));
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(0xa6111f2b);bg.setCornerRadius(30*unit);
        bg.setStroke(1,0x568ceac6);pill.setBackground(bg);
        pill.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        pill.setAlpha(0);
        Runnable remove;
        if(inside){
            FrameLayout parent=screen.findViewById(android.R.id.content);
            FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
            p.bottomMargin=Math.round(42*unit);
            parent.addView(pill,p);
            remove=()->parent.removeView(pill);
        }else{
            WindowManager wm=c.getSystemService(WindowManager.class);
            WindowManager.LayoutParams p=new WindowManager.LayoutParams(-2,-2,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT);
            p.alpha=.79f;
            p.gravity=Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL;p.y=Math.round(24*unit);
            try{wm.addView(pill,p);}catch(RuntimeException denied){
                Toast.makeText(app,message,Toast.LENGTH_SHORT).show();return;
            }
            remove=()->{if(pill.isAttachedToWindow())wm.removeView(pill);};
        }
        pill.animate().alpha(1f).setDuration(120).start();
        pill.postDelayed(()->pill.animate().alpha(0).setDuration(260).start(),1400);
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(remove,1700);
    }
}
