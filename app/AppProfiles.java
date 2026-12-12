package uk.savepoint.local;

import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static uk.savepoint.local.Snapshot.*;

final class AppProfiles {
    static final String PEANUTS="dev.nxnative.android.peanuts";
    final Link link;
    final Context c;
    final SharedPreferences p;
    volatile long cursor=System.currentTimeMillis();
    String foreground="";
    boolean scheduled;
    AppProfiles(Link link){
        this.link=link;c=link.context;p=link.prefs;
        link.worker.execute(this::arm);
    }
    // Called on the sync worker. No timers when idle or locked.
    void arm(){
        if(scheduled||!link.auto()||!visible()||!access(c)||!Settings.canDrawOverlays(c))return;
        for(String k:link.enabled())if(p.contains("notice."+k)&&alerts(app(k))){
            scheduled=true;
            link.worker.schedule(()->{
                scheduled=false;
                try{checkLaunch();}catch(Exception ignored){}
                arm();
            },2,TimeUnit.SECONDS);
            return;
        }
    }
    void discard(String key){
        if(p.contains("notice."+key))p.edit().remove("notice."+key).remove("arrived."+key).apply();
    }
    static boolean access(Context c){
        return c.getSystemService(AppOpsManager.class).checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),c.getPackageName())==AppOpsManager.MODE_ALLOWED;
    }
    String app(String game){return p.getString("owner."+game,PEANUTS);}
    boolean active(String pkg){return !p.getBoolean("paused."+pkg,false);}
    boolean alerts(String pkg){return p.getBoolean("alerts."+pkg,true);}
    List<String> apps(){
        List<String> apps=new ArrayList<>();apps.add(PEANUTS);
        for(String k:p.getAll().keySet())if(k.startsWith("profile."))apps.add(k.substring(8));
        return apps;
    }
    void discover(){
        if(!p.getBoolean("library",false)||!active(PEANUTS))return;
        File[] entries=Storage.defaults().listFiles();
        if(entries==null)return;
        List<String> existing=link.games();
        for(File dir:entries){
            String key=dir.getName();
            if(!key.matches("[a-fA-F0-9]{16}")||!dir.isDirectory()||existing.contains(key)
                ||existing.contains("once--"+key)||existing.contains("trial-"+key)
                ||!sibling(dir,".lock").isFile()||key.equals(Vault.DEMO))continue;
            try{
                Vault v=new Vault(Storage.defaults(),link.privateRoot,key,link.model);
                v.live=true;
                v.scanLocal();
                p.edit().putBoolean("allow."+key,true).commit();
                link.dirty=true;link.log("Added · "+link.title(key));
            }catch(IOException e){link.held.put(key,e.getMessage());}
        }
    }
    void remember(String game){
        if(game.startsWith("once--")||game.equals(Vault.DEMO)||game.startsWith("trial-")||!alerts(app(game)))return;
        try{
            Vault v=link.open(game);Revision h=v.head();
            if(h!=null&&!v.pending()&&v.conflict()==null){
                p.edit().putString("notice."+game,h.id).putLong("arrived."+game,System.currentTimeMillis()).apply();
                arm();
            }
        }catch(IOException ignored){}
    }
    boolean visible(){
        return c.getSystemService(PowerManager.class).isInteractive()
                && !c.getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
    // Keep a transient foreground package only. Never persist usage events.
    void checkLaunch()throws Exception{
        if(!link.auto()||!visible()) {cursor=System.currentTimeMillis();return;}
        List<String> pending=new ArrayList<>();
        for(String k:link.enabled())if(p.contains("notice."+k)&&alerts(app(k)))pending.add(k);
        long now=System.currentTimeMillis();
        if(pending.isEmpty()||!access(c)){cursor=now;foreground="";return;}
        UsageStatsManager mgr=c.getSystemService(UsageStatsManager.class);
        UsageEvents events=mgr.queryEvents(Math.max(now-10000,cursor),now);
        cursor=now;
        if(events==null)return;
        UsageEvents.Event e=new UsageEvents.Event();
        String launch=null;long at=0;
        while(events.hasNextEvent()){
            events.getNextEvent(e);
            if(e.getEventType()!=UsageEvents.Event.MOVE_TO_FOREGROUND)continue;
            String pkg=e.getPackageName();
            if(pkg!=null && !pkg.equals(foreground)){
                foreground=pkg;launch=pkg;at=e.getTimeStamp();
            }
        }
        if(launch==null || !active(launch) || !Settings.canDrawOverlays(c))return;
        List<String> verified=new ArrayList<>();
        for(String game:pending){
            if(!app(game).equals(launch)||p.getLong("arrived."+game,0)>at||link.held.containsKey(game))continue;
            try{
                Vault v=link.open(game);Revision h=v.head();
                if(h==null || v.pending() || v.conflict()!=null || !h.id.equals(p.getString("notice."+game,""))){discard(game);continue;}
                if(v.folder==null){
                    v.checkStable();if(!h.hash.equals(fingerprint(v.base)))continue;v.checkStable();
                }else v.archive(h);
                verified.add(game);
            }catch(IOException ignored){}
        }
        if(verified.isEmpty()||!visible()||cursor>now)return;
        UsageEvents recent=mgr.queryEvents(now,System.currentTimeMillis());
        while(recent!=null&&recent.hasNextEvent()){
            recent.getNextEvent(e);
            if(e.getEventType()==1&&!foreground.equals(e.getPackageName()))return;
        }
        SharedPreferences.Editor edit=p.edit();
        for(String k:verified)edit.remove("notice."+k).remove("arrived."+k);
        edit.apply();
        String titles=link.title(verified.get(0))+(verified.size()>1?" + "+(verified.size()-1)+" more":"");
        String message=titles+(PEANUTS.equals(launch)?" · Save synced":" · Backup received");
        new Handler(Looper.getMainLooper()).post(()->{if(visible()&&Receipt.current.get()==null)Receipt.show(c,message);});
    }
}
