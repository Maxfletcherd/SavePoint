package uk.savepoint.local;

import android.app.*;
import android.content.*;
import android.os.*;

public class Background extends Service {
    static Notification notification(Context c,String text,boolean ongoing){
        String id=ongoing?"connection":"events";
        NotificationManager m=c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel(id,ongoing?"Handheld connection":"Save transfers",
            ongoing?NotificationManager.IMPORTANCE_LOW:NotificationManager.IMPORTANCE_DEFAULT));
        return new Notification.Builder(c,id).setContentTitle("SavePoint").setContentText(text)
            .setSmallIcon(c.getApplicationInfo().icon).setOngoing(ongoing).setAutoCancel(!ongoing)
            .setContentIntent(PendingIntent.getActivity(c,1,new Intent(c,Main.class),PendingIntent.FLAG_IMMUTABLE)).build();
    }
    static void notice(Context c,String message){
        try{c.getSystemService(NotificationManager.class).notify(42,notification(c,message,false));}
        catch(RuntimeException ignored){}
    }
    final BroadcastReceiver screen=new BroadcastReceiver(){
        public void onReceive(Context c,Intent i){
            Link link=Link.get(c);
            if(link.auto())link.worker.execute(link::screenChanged);
        }
    };
    public void onCreate(){
        super.onCreate();
        IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_OFF);f.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screen,f);
    }
    public void onDestroy(){unregisterReceiver(screen);super.onDestroy();}
    @Override public int onStartCommand(Intent i,int flags,int start){
        Link link=Link.get(this);
        if(!link.auto()){stopSelf();return START_NOT_STICKY;}
        startForeground(41,notification(this,"Listening for "+link.peer()+" on local Wi-Fi",true));
        link.doTask(link::start);
        return START_STICKY;
    }
    @Override public IBinder onBind(Intent i){return null;}
    public static class Boot extends BroadcastReceiver{
        public void onReceive(Context context,Intent i){
            if(Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()) && context.getSharedPreferences("link2",0).getBoolean("auto",false)){
                try{context.startForegroundService(new Intent(context,Background.class));}
                catch(RuntimeException e){notice(context,"Open SavePoint to resume sync");}
            }
        }
    }
}
