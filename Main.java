package uk.savepoint.local;

import android.app.*;
import android.os.*;
import android.content.*;
import android.net.Uri;
import android.provider.Settings;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import android.text.InputType;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.io.*;

public class Main extends Activity {
    static final int BG=0xff0b111d,RAIL=0xff101927,CARD=0xff172335,SOFT=0xff203148,
        MINT=0xff80efc5,INK=0xff101c24,WHITE=0xfff1f6ff,GRAY=0xffa2b3c9,AMBER=0xffffc66f,
        RED=0xffff9094,BLUE=0xff83beff;
    final String[] tabs={"Dashboard","Games","Devices","Backups","Settings"};
    Link link;
    LinearLayout root,rail,body;
    ScrollView scroll;
    int tab,seq;
    boolean wide,visible;
    AlertDialog dialog;
    CompletableFuture<Boolean> prompted;
    final Handler handler=new Handler(Looper.getMainLooper());
    final Runnable redraw=()->{if(visible && !isDestroyed())render(false);};
    int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    GradientDrawable box(int color,int radius){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));return g;
    }
    void pad(View v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));}
    LinearLayout line(LinearLayout parent,boolean row,int bg,int inset){
        LinearLayout v=new LinearLayout(this);v.setOrientation(row?0:1);
        if(bg!=0)v.setBackground(box(bg,16));pad(v,inset,inset);
        if(parent!=null)put(parent,v);return v;
    }
    <T extends View>T put(LinearLayout parent,T v){
        boolean row=parent.getOrientation()==0;
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(row?0:-1,-2,row?1:0);
        if(parent.getChildCount()>0){if(row)p.leftMargin=dp(9);else p.topMargin=dp(9);}
        parent.addView(v,p);return v;
    }
    TextView text(LinearLayout p,String s,int size,int color){
        TextView t=put(p,new TextView(this));t.setText(s);t.setTextSize(size);t.setTextColor(color);
        t.setTypeface(Typeface.create(color==GRAY?"sans-serif":"sans-serif-medium",Typeface.NORMAL));
        t.setIncludeFontPadding(false);t.setLineSpacing(dp(2),1);return t;
    }
    Button button(LinearLayout p,String s,int bg,Runnable action){
        Button b=put(p,new Button(this));b.setId(++seq);b.setAllCaps(false);b.setText(s);b.setTextSize(14);
        b.setTypeface(Typeface.create("sans-serif-medium",0));b.setMinHeight(dp(46));b.setMinimumHeight(dp(46));
        b.setStateListAnimator(null);b.setTextColor(bg==MINT?INK:WHITE);pad(b,10,7);
        StateListDrawable states=new StateListDrawable();
        GradientDrawable focus=box(bg==MINT?MINT:0xff28425a,12);focus.setStroke(dp(3),bg==MINT?WHITE:MINT);
        states.addState(new int[]{android.R.attr.state_pressed},box(0xff478e82,12));
        states.addState(new int[]{android.R.attr.state_focused},focus);
        states.addState(new int[0],box(bg,12));b.setBackground(states);
        b.setOnClickListener(v->action.run());return b;
    }
    LinearLayout card(){return line(body,false,CARD,15);}
    LinearLayout row(){return line(body,wide,0,0);}
    void eyebrow(LinearLayout p,String title){text(p,title.toUpperCase(Locale.UK),11,MINT).setLetterSpacing(.13f);}
    String date(long time){return time==0?"Never":new java.text.SimpleDateFormat("d MMM · HH:mm:ss",Locale.UK).format(new Date(time));}
    String info(Revision v){if(v.time==0)return "Verified starting copy   ·   "+v.bytes+" B";return v.author+"   ·   "+date(v.time)+"   ·   "+v.bytes+" B";}
    void go(int page){tab=page;if(page==2)link.worker.execute(()->link.discovery.broadcast(true));render(true);}
    public void onCreate(Bundle state){
        super.onCreate(state);link=Link.get(this);
        tab=state!=null?state.getInt("tab"):link.prefs.getBoolean("guided",false)?0:5;
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        layout();
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration cfg){super.onConfigurationChanged(cfg);layout();render(true);}
    void layout(){
        wide=getResources().getConfiguration().screenWidthDp>=620;
        root=line(null,wide,0,0);root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,w)->{v.setPadding(w.getSystemWindowInsetLeft(),w.getSystemWindowInsetTop(),w.getSystemWindowInsetRight(),w.getSystemWindowInsetBottom());return w;});
        rail=line(null,!wide,0,9);rail.setBackgroundColor(RAIL);
        ScrollView vertical=new ScrollView(this);
        if(wide){vertical.addView(rail);root.addView(vertical,new LinearLayout.LayoutParams(dp(157),-1));}
        else{
            HorizontalScrollView h=new HorizontalScrollView(this);h.addView(rail);root.addView(h,new LinearLayout.LayoutParams(-1,-2));
        }
        scroll=new ScrollView(this);scroll.setFillViewport(true);
        root.addView(scroll,new LinearLayout.LayoutParams(wide?0:-1,wide?-1:0,1));
        body=line(null,false,0,wide?19:14);scroll.addView(body);setContentView(root);
    }
    public void onResume(){
        super.onResume();Receipt.current=new java.lang.ref.WeakReference<Activity>(this);visible=true;link.update=()->{handler.removeCallbacks(redraw);handler.postDelayed(redraw,150);};
        link.doTask(()->{link.start();if(link.auto())link.setAuto(true);});render(false);
    }
    public void onPause(){
        Receipt.current.clear();visible=false;link.update=null;super.onPause();
        if(!link.auto() && link.approval==null)link.doTask(()->{if(!link.auto() && link.update==null)link.stop();});
    }
    public void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);state.putInt("tab",tab);}
    public void onBackPressed(){if(tab!=0)go(0);else super.onBackPressed();}
    public boolean dispatchKeyEvent(KeyEvent e){
        int k=e.getKeyCode();
        if(k==KeyEvent.KEYCODE_BUTTON_B||k==KeyEvent.KEYCODE_BUTTON_A||k==KeyEvent.KEYCODE_BUTTON_R1||k==KeyEvent.KEYCODE_BUTTON_L1){
            if(e.getAction()==KeyEvent.ACTION_UP){
                if(k==KeyEvent.KEYCODE_BUTTON_B)onBackPressed();
                else if(k==KeyEvent.KEYCODE_BUTTON_A){View v=getCurrentFocus();if(v!=null)v.performClick();}
                else go((Math.min(tab,4)+(k==KeyEvent.KEYCODE_BUTTON_R1?1:4))%5);
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
    void render(boolean reset){
        int prev=getCurrentFocus()==null?-1:getCurrentFocus().getId(),y=scroll.getScrollY();
        body.removeAllViews();rail.removeAllViews();seq=100;
        if(wide){
            LinearLayout logo=line(rail,true,0,3);
            ImageView icon=new ImageView(this);icon.setImageResource(getApplicationInfo().icon);
            logo.addView(icon,new LinearLayout.LayoutParams(dp(26),dp(26)));
            text(logo,"SavePoint",17,WHITE).setGravity(Gravity.CENTER_VERTICAL);
        }
        for(int i=0;i<=5;i++){
            final int to=i;
            Button b=button(rail,i==5?"Setup guide":tabs[i],tab==i?0xff1b3c3b:RAIL,()->go(to));
            if(wide)b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            else b.setLayoutParams(new LinearLayout.LayoutParams(-2,-2));
            if(tab==i)b.setTextColor(MINT);
        }
        if(wide)text(rail,"  L1 / R1    Switch tabs",11,GRAY);
        seq=200;
        LinearLayout header=line(body,true,0,0);
        text(header,tab<5?tabs[tab]:"Handheld setup",24,WHITE);
        text(header,link.model+"   ·   "+(link.inSession.get()?"Connecting":link.online()?"Online":"Offline"),13,
            link.inSession.get()?BLUE:link.online()?MINT:GRAY).setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        try{
            switch(tab){case 0:dashboard();break;case 1:games();break;case 2:devices();break;
                case 3:backups();break;case 4:settings();break;default:guide();}
        }catch(Exception e){text(body,"Storage check needed · "+e.getMessage(),14,RED);}
        if(reset){body.setAlpha(.65f);body.animate().alpha(1f).setDuration(140).start();}
        View focus=root.findViewById(reset || prev<0?201:prev);
        if(focus!=null && !root.isInTouchMode())focus.requestFocus();
        scroll.post(()->scroll.scrollTo(0,reset?0:y));
        if(link.compare!=null && link.approval!=null && prompted!=link.approval){
            if(dialog!=null)dialog.dismiss();
            CompletableFuture<Boolean> answer=link.approval;prompted=answer;
            dialog=new AlertDialog.Builder(this).setTitle("Compare on both screens")
                .setMessage(link.compare+"\n\nOnly confirm if the same six digits appear on your other handheld.")
                .setPositiveButton("Codes match",(d,i)->answer.complete(true))
                .setNegativeButton("Cancel",(d,i)->answer.complete(false)).setOnCancelListener(d->answer.complete(false)).show();
        }else if(link.compare==null && prompted!=null){
            if(dialog!=null)dialog.dismiss();prompted=null;
        }
    }
    void metric(LinearLayout p,String label,int n,int color,int target){
        button(p,n+"  "+label,CARD,()->go(target)).setTextColor(color);
    }
    void sync(String mode){link.doTask(()->link.connect(link.address(),"",mode));}
    void dashboard()throws Exception{
        int ok=0,pending=0,conflicts=0;
        for(String key:link.enabled()){
            Vault v=link.open(key);
            if(v.conflict()!=null)conflicts++;else if(v.pending()||link.held.containsKey(key))pending++;else if(v.head()!=null)ok++;
        }
        LinearLayout hero=line(body,false,0xff163137,16);
        eyebrow(hero,link.paired()?(link.auto()?"Automatic sync on":"Automatic sync paused"):"Private Wi-Fi");
        text(hero,link.paired()?link.model+"    ⇄    "+link.peer():"Connect your other handheld",20,WHITE);
        text(hero,link.paired()?"Last sync   "+date(link.prefs.getLong("last",0)):"Pair once. Practice with a disposable save before enabling games.",14,GRAY);
        button(hero,link.paired()?"Sync now":"Pair devices",MINT,()->{if(link.paired())sync("both");else go(2);});
        LinearLayout counts=line(body,true,0,0);
        metric(counts,"Current",ok,MINT,1);metric(counts,"Pending",pending,AMBER,1);metric(counts,"Conflicts",conflicts,RED,1);
        LinearLayout recent=card();eyebrow(recent,"Recent activity");
        text(recent,link.prefs.getString("history",link.status).split("\n",2)[0],14,WHITE);
        LinearLayout r=row();
        button(r,"Sync history",SOFT,this::history);button(r,"Manual transfers",SOFT,()->startActivity(new Intent(this,Manual.class)));
        if(link.games().size()==1){
            text(body,"Practice only. Real games stay off until you review them in Games on each handheld.",13,GRAY);
        }
        if(link.paired()){
            r=row();button(r,"Fetch latest saves",SOFT,()->sync("fetch"));button(r,"Send updated saves",SOFT,()->sync("send"));
        }
    }
    void history(){message("Sync history",link.prefs.getString("history","No transfers yet."));}
    void message(String title,String msg){
        new AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton("Close",null).show();
    }
    void confirm(String title,String msg,String yes,Runnable next){
        new AlertDialog.Builder(this).setTitle(title).setMessage(msg).setNegativeButton("Cancel",null)
            .setPositiveButton(yes,(d,i)->next.run()).show();
    }
    void guide(){
        boolean thor=link.model.toLowerCase(Locale.ROOT).contains("thor");
        LinearLayout intro=card();
        eyebrow(intro,link.model+"   /   Android "+Build.VERSION.RELEASE);
        text(intro,thor?"Use the top screen. Keep the lid open until the first transfer completes.":"Keep both handhelds awake during setup. The controller works with touch controls throughout.",14,WHITE);
        text(intro,"D-pad moves focus. A selects, B goes back. L1 and R1 switch tabs.",13,GRAY);
        button(intro,link.paired()?"Open dashboard":"Pair my handhelds",MINT,()->{link.prefs.edit().putBoolean("guided",true).apply();go(link.paired()?0:2);});
        LinearLayout c=card();eyebrow(c,"01    Local network");
        text(c,link.ip.isEmpty()?"Connect both devices to one Wi-Fi network.":"Connected   ·   "+link.ip,15,WHITE);
        text(c,"A hotspot works if it lets clients communicate. If discovery is blocked, enter the other handheld’s IP once.",14,GRAY);
        button(c,"Open Wi-Fi settings",SOFT,()->settingsIntent(new Intent(Settings.ACTION_WIFI_SETTINGS)));
        c=card();eyebrow(c,"02    Pair once");
        text(c,"Open Devices on both. Choose Show this device on one, then select it on the other. Verify the same six digits on both screens.",14,WHITE);
        button(c,"Devices",SOFT,()->go(2));
        c=card();eyebrow(c,"03    Test without game data");
        text(c,"In Games, create practice progress on one device only. Wait for Current on both, then repeat on the other. Real games stay off until you enable each one.",14,WHITE);
        button(c,"Open practice save",SOFT,()->go(1));
        c=card();eyebrow(c,"04    Peanuts Native");
        text(c,Storage.report(),14,WHITE);
        text(c,"Close the game on both systems. Check its Saves tab for the active folder and make a backup on each handheld. Only the default folder and first user are supported. A picked folder may leave an older copy behind. Never enable that old copy.",14,GRAY);
        text(c,"If restricted, use Peanuts’ Back up saves and SavePoint’s manual ZIP transfer. Android’s folder picker cannot unlock another app’s Android/data folder.",14,GRAY);
        button(c,"Peanuts app info",SOFT,()->appInfo("dev.nxnative.android.peanuts"));
        c=card();eyebrow(c,"05    Background access");
        text(c,thor?"If sync stops after closing the lid, check SavePoint under Battery and allow background activity. Deep sleep can still delay Wi-Fi.":"In App info, open App battery usage and allow background use if transfers stop during sleep.",14,GRAY);
        access(c);
        button(body,"Finish setup",MINT,()->{link.prefs.edit().putBoolean("guided",true).apply();go(0);});
    }
    void settingsIntent(Intent intent){
        try{startActivity(intent);}catch(Exception e){message("Settings unavailable","Open Android Settings and choose Apps, then SavePoint.");}
    }
    void appInfo(String pkg){settingsIntent(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+pkg)));}
    void access(LinearLayout c){
        boolean overlay=Settings.canDrawOverlays(this);
        text(c,"Wake confirmation",16,WHITE);
        text(c,"After a verified save, a small message appears once at wake or unlock. Allow notifications and choose SavePoint in Display over other apps for the translucent version. It never takes controller focus or intercepts taps.",13,GRAY);
        button(c,"Preview sync message",SOFT,()->Receipt.show(getApplicationContext(),"SavePoint save synced"));
        button(c,overlay?"Display over other apps on · Manage":"Allow display over other apps",
            SOFT,()->settingsIntent(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName()))));
        boolean allowed=getSystemService(NotificationManager.class).areNotificationsEnabled();
        button(c,allowed?"Notifications on · Manage":"Allow notifications",SOFT,()->{
            if(!allowed && Build.VERSION.SDK_INT>=33 && !link.prefs.getBoolean("asked",false)){
                link.prefs.edit().putBoolean("asked",true).apply();
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},100);
            }else settingsIntent(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));
        });
        boolean exempt=getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
        text(c,exempt?"Battery optimisation off":"Android may defer transfers in deep sleep. Unrestricted battery use can help and uses more power.",13,GRAY);
        button(c,"SavePoint app info · Battery",SOFT,()->appInfo(getPackageName()));
        button(c,"Battery optimisation list",SOFT,()->settingsIntent(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
    }
    void devices(){
        LinearLayout c=card();eyebrow(c,"This handheld");
        text(c,link.model+"    ·    "+(link.ip.isEmpty()?"No Wi-Fi":link.ip),18,WHITE);
        text(c,link.status,14,GRAY);
        if(link.paired()){
            c=card();eyebrow(c,link.online()?"Trusted   /   Online":"Trusted   /   Offline");
            text(c,link.peer()+"   ·   "+link.address(),18,WHITE);
            if(link.games().size()==1)button(c,"Next · Try a practice transfer",SOFT,()->go(1));
            button(c,link.auto()?"Pause automatic sync":"Resume automatic sync",MINT,()->link.doTask(()->{link.setAuto(!link.auto());link.log(link.auto()?"Automatic sync on":"Automatic sync paused");}));
            button(c,"Reconnect by IP",SOFT,this::addressDialog);
            button(c,"Remove trusted device",SOFT,()->confirm("Remove "+link.peer()+"?","Versions remain here. Remove the pairing on the other handheld too before pairing again.","Remove",()->link.doTask(()->{
                link.setAuto(false);Trust.forget(link.prefs);link.seen=0;link.log("Pairing removed");
            })));
        }else{
            c=card();eyebrow(c,"Pair once");
            text(c,"On one handheld, show this device. On the other, select its address below. Compare the six digits on both screens.",14,WHITE);
            button(c,link.code().isEmpty()?"Show this device":"Waiting for other handheld · Cancel",MINT,()->{
                if(link.code().isEmpty())link.invite();else link.offer="";render(false);
            });
            c=card();eyebrow(c,"Nearby handhelds");
            for(String address:new TreeSet<>(link.discovery.nearby.values()))
                button(c,"Pair with "+address,SOFT,()->link.doTask(()->link.connect(address,"","both")));
            if(link.discovery.nearby.isEmpty())text(c,"Open SavePoint on the same Wi-Fi to discover devices.",14,GRAY);
            button(c,"Enter IP manually",SOFT,this::addressDialog);
        }
    }
    void addressDialog(){
        EditText field=new EditText(this);field.setInputType(InputType.TYPE_CLASS_PHONE);field.setHint("192.168.…");
        if(link.paired())field.setText(link.address());
        new AlertDialog.Builder(this).setTitle("Other handheld’s IP").setView(field).setNegativeButton("Cancel",null)
            .setPositiveButton("Connect",(d,i)->{String host=field.getText().toString().trim();link.doTask(()->link.connect(host,"","both"));}).show();
    }
    void games()throws Exception{
        LinearLayout actions=row();
        button(actions,"Create practice progress",MINT,()->link.doTask(link::sample));
        button(actions,"Rescan games",SOFT,()->link.doTask(()->{link.rescan();link.log("Scan complete");}));
        text(body,link.status,13,GRAY);
        for(String key:link.games()){
            Vault v=link.open(key);Revision h=v.head(),other=v.conflict();
            boolean off=link.prefs.getBoolean("off."+key,false);
            LinearLayout c=card();
            String status=other!=null?"Conflict":off?"Paused":link.held.containsKey(key)?link.held.get(key):h==null?"No progress":v.pending()?"Pending":"Current";
            if(v.once && status.equals("Current"))status=v.complete()?"Handoff complete":"Matching starting copies";
            text(c,status,13,other!=null?RED:off||h==null?GRAY:link.held.containsKey(key)||v.pending()?AMBER:MINT);
            text(c,link.title(key),18,WHITE);
            text(c,v.once?(v.readOnly?"One save · send only":"One save · receive only"):v.readOnly?"Read-only test · committed saves only":v.inbox?"Private inbox · Peanuts unchanged":key.equals(Vault.DEMO)?"Isolated test · no game data":key,13,GRAY);
            if(h!=null)text(c,(other==null?"":"Local    ")+info(h)+"   ·   "+h.hash.substring(0,10),14,WHITE);
            if(v.complete())button(c,"Enable two-way sync",MINT,()->confirm("Enable two-way sync?",
                "Use the completed handoff as the last common version. Enable on both devices. Back up before replacing progress and wait while the receiving game runs.",
                "Enable",()->link.doTask(()->link.promote(key))));
            if(other!=null){
                text(c,"Peer    "+info(other)+"   ·   "+other.hash.substring(0,10),14,WHITE);
                LinearLayout r=line(c,wide,0,0);
                button(r,"Keep local",SOFT,()->resolve(key,h,h,other));
                button(r,"Keep peer version",SOFT,()->resolve(key,other,h,other));
                button(r,"Decide later",SOFT,()->go(0));
            }
            LinearLayout r=line(c,wide,0,0);
            button(r,off?"Enable sync":"Pause this game",SOFT,()->link.doTask(()->{
                link.prefs.edit().putBoolean("off."+key,!off).apply();link.rescan();
            }));
            button(r,"Backup history",SOFT,()->go(3));
            if(key.startsWith("trial-")||key.startsWith("once--"))button(r,"End test",SOFT,()->link.doTask(()->{
                link.prefs.edit().remove("allow."+key).commit();link.rescan();link.log("Test ended · private copies retained");
            }));
            else if(!key.equals(Vault.DEMO))button(r,"Name game",SOFT,()->titleDialog(key));
        }
        LinearLayout c=card();eyebrow(c,"Peanuts Native · off by default");
        text(c,"Verify the default folder in Peanuts on both devices. Custom folders and additional profiles require manual transfer.",14,GRAY);
        File[] dirs=Storage.defaults().listFiles();
        if(dirs!=null)for(File f:dirs){
            String key=f.getName();
            if(!key.matches("[0-9a-fA-F]{16}")||!f.isDirectory()||link.games().contains(key)||link.games().contains("trial-"+key)||link.games().contains("once--"+key))continue;
            button(c,"Review   ·   "+link.title(key)+"   ·   "+key,SOFT,()->new AlertDialog.Builder(this).setTitle(link.title(key))
                .setItems(new String[]{"Test · Send read-only copy","Test · Receive in private inbox","Send next save only","Receive next save only","Review live sync…"},(d,index)->{
                    if(index<2){
                        confirm(index==0?"Send a read-only copy?":"Receive in a private inbox?",
                            "Use the opposite test option on the other handheld. SavePoint copies committed saves over local Wi-Fi. Both Peanuts folders remain unchanged.",
                            "Start test",()->link.doTask(()->link.trial(key,index==1)));
                        return;
                    }
                    if(index<4){
                        confirm(index==2?"Send the next save?":"Apply the next save?",
                            "Both devices must start with matching backups. The sender stays read-only. The receiver applies one new save under the game lock, then stops. Keep the receiving game closed.",
                            "Prepare",()->link.doTask(()->link.handoff(key,index==3)));
                        return;
                    }
                    confirm("Enable "+link.title(key)+"?","Experimental. Only continue with a separate backup on BOTH devices and both games closed. Verify this is the active first-user save in the default location. This permits automatic transfers and replacement of this game’s progress after a verified local snapshot. Different histories require a choice.","Enable game",()->link.doTask(()->{
                Vault v=new Vault(Storage.defaults(),link.privateRoot,key,link.model);
                v.scanLocal();link.prefs.edit().putBoolean("allow."+key,true).commit();link.rescan();link.scheduleScan();
            }));}).setNegativeButton("Cancel",null).show());
        }
    }
    void titleDialog(String key){
        EditText e=new EditText(this);e.setHint("Local game name");
        new AlertDialog.Builder(this).setTitle("Game title").setView(e).setPositiveButton("Save",(d,i)->{
            String s=e.getText().toString().trim();
            if(!s.isEmpty())link.prefs.edit().putString("title."+key,s).apply();render(false);
        }).setNegativeButton("Cancel",null).show();
    }
    void resolve(String key,Revision chosen,Revision h,Revision other){
        confirm(other==null?"Restore backup?":"Keep this progress?",info(chosen)+"\n\nThis creates a new version and queues it for the other handheld. Previous progress stays in local backups.","Use this version",()->link.doTask(()->{
            link.open(key).choose(chosen.id,h.id,other==null?null:other.id);link.log("Restored · "+link.title(key));link.scheduleScan();
        }));
    }
    void backups()throws Exception{
        text(body,"Up to "+link.prefs.getInt("retain",10)+" previous versions per game · stored on this handheld",14,GRAY);
        for(String key:link.games()){
            Vault v=link.open(key);Revision h=v.head(),other=v.conflict();
            LinearLayout c=card();eyebrow(c,link.title(key));
            if(v.readOnly||v.inbox||v.once){
                text(c,v.once?"Single handoff · verified copies":v.inbox?"Private inbox · verified test copies":"Read-only source · no restore into Peanuts",14,GRAY);
                if(h!=null)text(c,info(h)+"   ·   "+h.hash.substring(0,10),14,WHITE);
                for(String id:v.history())text(c,info(v.read(id)),13,GRAY);
                continue;
            }
            if(other!=null){button(c,"Review conflict first",SOFT,()->go(1));continue;}
            if(v.history().isEmpty())text(c,"Previous saves will appear here.",14,GRAY);
            for(String id:v.history()){
                Revision old=v.read(id);button(c,"Restore   ·   "+info(old),SOFT,()->resolve(key,old,h,null));
            }
        }
        button(body,"Received ZIPs and manual transfers",SOFT,()->startActivity(new Intent(this,Manual.class)));
    }
    void settings(){
        LinearLayout c=card();eyebrow(c,"Automatic sync");
        text(c,"A paired connection can resume after reboot. SavePoint briefly keeps the CPU awake after writes. Deep sleep or Wi-Fi isolation can delay delivery.",14,GRAY);
        button(c,link.auto()?"Pause automatic sync":link.paired()?"Resume automatic sync":"Pair devices",MINT,()->{
            if(!link.paired())go(2);else link.doTask(()->link.setAuto(!link.auto()));
        });
        access(c);
        c=card();eyebrow(c,"Storage");
        text(c,Storage.report(),14,WHITE);
        button(c,"Keep "+link.prefs.getInt("retain",10)+" previous versions",SOFT,()->{
            int[] choices={5,10,20,30};
            new AlertDialog.Builder(this).setTitle("Older versions expire on the next change")
                .setItems(new String[]{"5 backups","10 backups","20 backups","30 backups"},(d,i)->{
                    link.prefs.edit().putInt("retain",choices[i]).apply();render(false);
                }).show();
        });
        button(c,"View sync history",SOFT,this::history);
        c=card();eyebrow(c,"SavePoint   /   0.2.0 alpha 4");
        text(c,"Install the signed APK over this app. If Android reports a signature mismatch, cancel and keep the installed app. Updates require GitHub access. Sync stays local.",14,GRAY);
        button(c,"Open private releases",SOFT,()->settingsIntent(new Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/Maxfletcherd/SavePoint/releases"))));
    }
}
