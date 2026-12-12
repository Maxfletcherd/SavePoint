package uk.savepoint.local;

import android.content.*;
import android.os.*;
import android.net.*;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static uk.savepoint.local.Snapshot.*;

final class Link implements Exchange.Library {
    static final int PORT=45832;
    static Link instance;
    static synchronized Link get(Context context){
        if(instance==null)instance=new Link(context.getApplicationContext());
        return instance;
    }
    final Context context;
    final SharedPreferences prefs;
    final File demo,privateRoot;
    final ScheduledThreadPoolExecutor worker=new ScheduledThreadPoolExecutor(1);
    final AtomicBoolean inSession=new AtomicBoolean();
    final Discovery discovery;
    final String id,model=Build.MODEL;
    final Map<String,String> titles=new HashMap<>();
    volatile String status="Ready",ip="",offer="";
    volatile long offerUntil,seen;
    long lastAttempt,lastFull;
    volatile boolean dirty=true;
    boolean needScan(){
        return dirty || !held.isEmpty() || pending() || SystemClock.elapsedRealtime()-lastFull>300000;
    }
    boolean second(){return id.compareTo(prefs.getString("peer",""))>0;}
    boolean pending(){
        for(String k:enabled())try{
            Vault v=open(k);
            if(v.pending() && v.conflict()==null)return true;
        }catch(IOException ignored){}
        return false;
    }
    volatile Runnable update;
    volatile String compare;
    volatile CompletableFuture<Boolean> approval;
    volatile ServerSocket listener;
    volatile boolean active;
    final List<FileObserver> watchers=new ArrayList<>();
    ScheduledFuture<?> delayed;
    final PowerManager.WakeLock wake;
    void hold(){if(auto()&&!wake.isHeld())wake.acquire(45000);}
    void release(){if(wake.isHeld())wake.release();}
    final Map<String,String> held=new ConcurrentHashMap<>();
    interface Task{void run()throws Exception;}

    Link(Context c){
        wake=c.getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"SavePoint:handoff");
        wake.setReferenceCounted(false);
        context=c;prefs=c.getSharedPreferences("link2",0);
        id=prefs.getString("id",UUID.randomUUID().toString().replace("-","").substring(0,12));
        prefs.edit().putString("id",id).apply();
        try(BufferedReader in=new BufferedReader(new InputStreamReader(c.getAssets().open("titles.tsv"),"UTF-8"))){
            for(String line;(line=in.readLine())!=null;){
                String[] pair=line.split("\t",2);if(pair.length==2)titles.put(pair[0],pair[1]);
            }
        }catch(IOException ignored){}
        demo=new File(c.getFilesDir(),"practice");
        privateRoot=new File(c.getFilesDir(),"versions");
        discovery=new Discovery(c,id,()->{refresh();worker.execute(()->automatic(false));});
        worker.setRemoveOnCancelPolicy(true);
        worker.scheduleWithFixedDelay(()->{
            if(auto() && active){
                try{
                    String address=lan().getHostAddress();
                    if(!address.equals(ip)){stop();start();return;}
                }catch(IOException e){seen=0;refresh();return;}
                if(!held.isEmpty() || (!online() && needScan()))rescan();
                automatic(false);
            }
        },10,60,TimeUnit.SECONDS);
        ConnectivityManager net=(ConnectivityManager)c.getSystemService(Context.CONNECTIVITY_SERVICE);
        try{net.registerNetworkCallback(new NetworkRequest.Builder().clearCapabilities()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),new ConnectivityManager.NetworkCallback(){
                public void onAvailable(Network n){worker.execute(()->{if(active){try{if(!lan().getHostAddress().equals(ip)){stop();start();}}catch(IOException ignored){}}});}
                public void onLost(Network n){seen=0;refresh();}
                public void onLinkPropertiesChanged(Network n,LinkProperties lp){
                    worker.execute(()->{if(active)try{if(!lan().getHostAddress().equals(ip)){stop();start();}}catch(IOException ignored){}});
                }
            });}catch(Exception ignored){}
    }
    boolean paired(){return prefs.contains("blob");}
    boolean auto(){return paired() && prefs.getBoolean("auto",false);}
    boolean online(){return paired() && seen>0 && SystemClock.elapsedRealtime()-seen<90000;}
    String peer(){return prefs.getString("name","Not paired");}
    String code(){return SystemClock.elapsedRealtime()<offerUntil?offer:"";}
    void refresh(){Runnable r=update;if(r!=null)r.run();}
    void log(String note){
        String history=android.text.format.DateFormat.format("dd MMM  HH:mm",new Date())+"    "+note+"\n"+prefs.getString("history","");
        prefs.edit().putString("history",history.substring(0,Math.min(4096,history.length()))).apply();
        status=note;refresh();
    }
    void fail(Exception e){
        String s=e.getMessage();
        if(e instanceof ConnectException || e instanceof SocketTimeoutException || e instanceof NoRouteToHostException || e instanceof EOFException)
            s="Peer unavailable · changes stay queued";
        if(s==null)s="Connection interrupted";
        if(!s.equals(status)){log(s);if(auto())Background.notice(context,s);}
    }
    void doTask(Task t){
        worker.execute(()->{try{t.run();}catch(Exception e){fail(e);}finally{refresh();}});
    }
    public Vault open(String game)throws IOException {
        require(game.equals(Vault.DEMO)||prefs.getBoolean("allow."+game,false),"Game not enabled");
        boolean once=game.startsWith("once--");
        boolean trial=once||game.startsWith("trial-");
        String title=trial?game.substring(6):game;
        boolean inbox=trial && prefs.getBoolean("inbox."+title,false);
        File root=inbox && !once?new File(context.getFilesDir(),"inbox"):game.equals(Vault.DEMO)?demo:Storage.defaults();
        File versions=once?new File(privateRoot,inbox?"handoff-in":"handoff-out"):trial?new File(privateRoot,inbox?"received":"outbound"):privateRoot;
        Vault v=new Vault(root,versions,title,model);
        v.live=!trial && !game.equals(Vault.DEMO);v.once=once;v.inbox=inbox && !once;v.readOnly=trial && !inbox;
        v.retain=prefs.getInt("retain",10);
        return v;
    }
    void promote(String key)throws IOException{
        require(key.startsWith("once--"),"Not a handoff");
        Vault source=open(key);
        require(source.complete(),"Finish the first handoff");
        String title=key.substring(6);
        Vault target=new Vault(Storage.defaults(),privateRoot,title,model);
        Revision common=source.head();
        if(target.head()==null){
            target.keep(common,source.archive(common));target.advance(common,false);target.ack(common.id);
        }else require(target.head().id.equals(common.id),"Existing history needs review");
        require(prefs.edit().remove("allow."+key).putBoolean("allow."+title,true)
            .putBoolean("off."+title,false).commit(),"Settings unavailable");
        if(!source.readOnly)rememberReceipt(title);
        log("Two-way sync enabled · "+title(title));
        rescan();scheduleScan();
    }
    void handoff(String title,boolean receiver)throws IOException{
        require(title.matches("[0-9a-fA-F]{16}") && !games().contains(title),"Invalid game");
        String key="once--"+title;
        Vault v=new Vault(Storage.defaults(),new File(privateRoot,receiver?"handoff-in":"handoff-out"),title,model);
        v.once=true;v.readOnly=!receiver;
        require(!v.complete(),"Handoff already completed");
        v.scanLocal();
        prefs.edit().putBoolean("inbox."+title,receiver).putBoolean("allow."+key,true).commit();
        log("Starting copy verified · "+title(title));
        rescan();scheduleScan();
    }
    void trial(String title,boolean inbox)throws IOException{
        require(title.matches("[0-9a-fA-F]{16}") && !games().contains(title),"Invalid title");
        if(inbox){
            File dir=new File(context.getFilesDir(),"inbox");
            dir.mkdirs();new File(dir,title+".lock").createNewFile();
        }
        prefs.edit().putBoolean("inbox."+title,inbox).putBoolean("allow.trial-"+title,true)
            .putBoolean("off.trial-"+title,false).commit();
        log(inbox?"Private inbox ready":"Read-only test enabled");
        rescan();scheduleScan();
    }
    List<String> games(){
        TreeSet<String> ids=new TreeSet<>();ids.add(Vault.DEMO);
        for(String k:prefs.getAll().keySet())if(k.startsWith("allow.")&&prefs.getBoolean(k,false))ids.add(k.substring(6));
        return new ArrayList<>(ids);
    }
    public List<String> enabled(){
        List<String> ids=games();ids.removeIf(k->prefs.getBoolean("off."+k,false));return ids;
    }
    void rememberReceipt(String game){
        if(!model.toLowerCase(Locale.ROOT).contains("odin") || game.startsWith("trial-"))return;
        try{
            Vault v=open(game);Revision h=v.head();
            if(h!=null && !v.pending() && v.conflict()==null)
                prefs.edit().putString("receipt",game).putString("receivedId",h.id).commit();
        }catch(IOException ignored){}
    }
    void wakeReceipt(){
        String game=prefs.getString("receipt",null);
        if(game==null || !auto() || !enabled().contains(game) || held.containsKey(game)
                || !context.getSystemService(PowerManager.class).isInteractive()
                || context.getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()
                || !context.getSystemService(android.app.NotificationManager.class).areNotificationsEnabled())return;
        try{
            Vault v=open(game);Revision h=v.head();
            if(h==null || v.pending() || v.conflict()!=null || !h.id.equals(prefs.getString("receivedId","")))return;
            v.checkStable();
            if(!h.hash.equals(fingerprint(v.base)))return;
            v.checkStable();
            if(!prefs.edit().remove("receipt").remove("receivedId").commit())return;
            new Handler(Looper.getMainLooper()).post(()->android.widget.Toast.makeText(context,
                    "SavePoint save synced",android.widget.Toast.LENGTH_LONG).show());
        }catch(IOException ignored){}
    }
    public void event(String game,String note){
        if("Received".equals(note))rememberReceipt(game);
        if("Sent".equals(note)||"Received".equals(note)||"Conflict".equals(note)){
            boolean asleep=!context.getSystemService(PowerManager.class).isInteractive();
            String message=note+" · "+title(game)+(asleep?" · screen off":"");
            if(game.equals(Vault.DEMO) && !note.equals("Conflict"))
                android.util.Log.i("SavePointTest",note+" practice, interactive="+!asleep);
            if(!message.equals(status)){log(message);Background.notice(context,message);}
        }
        if(note.equals("Current")||note.equals("Received")||note.equals("Sent")) held.remove(game);
        else if(!note.matches("Conflict|Behind|Empty|Matched|Read only"))held.put(game,note);
        if(note.equals("Received")||note.equals("Sent"))
            prefs.edit().putLong("last",System.currentTimeMillis()).apply();
    }
    String title(String key){if(key.startsWith("trial-")||key.startsWith("once--"))key=key.substring(6);return prefs.getString("title."+key,key.equals(Vault.DEMO)?"Practice save":titles.getOrDefault(key.toUpperCase(Locale.ROOT),key));}
    void sample()throws Exception{
        Vault v=open(Vault.DEMO);
        v.lock(()->{
            write(new File(v.base,"slot/progress.dat"),(model+" "+UUID.randomUUID()).getBytes("UTF-8"));
            write(sibling(v.base,"_device/index.bin"),UUID.randomUUID().toString().getBytes("UTF-8"));
            return null;
        });
        log("Practice progress created · waiting for writes");scheduleScan();
    }
    void rescan(){
        dirty=false;lastFull=SystemClock.elapsedRealtime();
        for(String game:enabled())try{
            Vault v=open(game);String before=v.p.getProperty("head");
            Revision current=v.scanLocal();held.remove(game);
            if(current!=null && !current.id.equals(before))log("Queued · "+title(game));
        }catch(IOException e){held.put(game,e.getMessage());}
        watch();refresh();
    }
    synchronized void scheduleScan(){
        dirty=true;
        hold();
        if(delayed!=null)delayed.cancel(false);
        delayed=worker.schedule(()->{
            try{
                rescan();
                if(pending()||!online()||SystemClock.elapsedRealtime()-seen>15000)automatic(true);
            }finally{release();}
        },second()?6:4,TimeUnit.SECONDS);
    }
    void observe(File dir,int depth){
        if(!dir.isDirectory() || depth>22 || watchers.size()>=180 || java.nio.file.Files.isSymbolicLink(dir.toPath()))return;
        FileObserver w=new FileObserver(dir.getPath(),FileObserver.CLOSE_WRITE|FileObserver.MOVED_TO|FileObserver.MOVED_FROM|FileObserver.CREATE|FileObserver.DELETE){
            public void onEvent(int event,String path){if(auto())scheduleScan();}
        };
        watchers.add(w);w.startWatching();
        File[] list=dir.listFiles();if(list!=null)for(File f:list)if(f.isDirectory())observe(f,depth+1);
    }
    void watch(){
        for(FileObserver w:watchers)w.stopWatching();watchers.clear();
        if(auto())for(String game:enabled())try{
            Vault v=open(game);if(v.complete())continue;File base=v.base;observe(base,0);observe(sibling(base,"_device"),0);
        }catch(IOException ignored){}
    }
    void start(){
        if(active)return;
        active=true;
        try{
            demo.mkdirs();sibling(new File(demo,Vault.DEMO),".lock").createNewFile();
            InetAddress local=lan();ip=local.getHostAddress();
            ServerSocket server=new ServerSocket();server.setReuseAddress(true);
            server.bind(new InetSocketAddress(local,PORT),3);listener=server;
            new Thread(()->listen(server),"SavePoint listener").start();
            discovery.start();
        }catch(Exception e){ip="";status="Join a local Wi-Fi network";}
        rescan();automatic(false);
    }
    static InetAddress lan()throws IOException{
        for(NetworkInterface n:Collections.list(NetworkInterface.getNetworkInterfaces())){
            if(!n.isUp()||!n.getName().matches("(wlan|ap|swlan|softap)[0-9]+"))continue;
            for(InetAddress a:Collections.list(n.getInetAddresses()))
                if(a instanceof Inet4Address && a.isSiteLocalAddress())return a;
        }
        throw new IOException("Wi-Fi unavailable");
    }
    void stop(){
        active=false;discovery.stop();
        try{if(listener!=null)listener.close();}catch(IOException ignored){}
        listener=null;ip="";
        for(FileObserver w:watchers)w.stopWatching();watchers.clear();
    }
    void listen(ServerSocket server){
        while(!server.isClosed())try{
            Socket socket=server.accept();
            if(!socket.getInetAddress().isSiteLocalAddress()||(!auto()&&code().isEmpty())||!inSession.compareAndSet(false,true)){
                socket.close();continue;
            }
            doTask(()->{
                try(Socket s=socket){if(server==listener && (auto()||!code().isEmpty()))session(s,false,code(),"both");}
                finally{inSession.set(false);}
            });
        }catch(IOException e){break;}
    }
    void invite(){
        if(paired())return;
        worker.execute(()->discovery.broadcast(true));offer="waiting";offerUntil=SystemClock.elapsedRealtime()+180000;refresh();
        worker.schedule(this::refresh,181,TimeUnit.SECONDS);
    }
    void connect(String host,String code,String mode)throws Exception {
        require(host.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}"),"Enter a local IPv4 address");
        InetAddress addr=InetAddress.getByName(host);
        require(addr.isSiteLocalAddress()&&!host.equals(ip),"Choose the other handheld");
        if(!inSession.compareAndSet(false,true))return;
        refresh();
        try(Socket socket=new Socket()){
            socket.bind(new InetSocketAddress(lan(),0));socket.connect(new InetSocketAddress(addr,PORT),4500);
            session(socket,true,code,mode);
        }catch(Exception e){if(SystemClock.elapsedRealtime()-seen>15000)seen=0;throw e;}
        finally{inSession.set(false);refresh();}
    }
    void session(Socket socket,boolean client,String code,String mode)throws Exception{
        boolean pairing=!paired();
        if(pairing){ require(client || !code.isEmpty(),"Pairing closed"); code=Pairing.handshake(socket,client); }
        String host=socket.getInetAddress().getHostAddress();
        Channel ch=new Channel(socket,!client,pairing?code:Trust.load(prefs));
        ch.say(id);ch.say(model);
        String other=ch.hear(),name=ch.hear();
        require(other.matches("[0-9a-f]{12}")&&!other.equals(id)&&name.length()<=64,"Invalid device");
        if(pairing){
            if(!client)require(!code().isEmpty(),"Pairing expired");
            socket.setSoTimeout(100000);
            CompletableFuture<Boolean> decision=new CompletableFuture<>();
            approval=decision;compare=Pairing.digits(ch.secret);refresh();
            try{
                boolean yes=decision.get(90,TimeUnit.SECONDS);
                ch.say(yes?"yes":"no");
                require(yes && ch.hear().equals("yes"),"Pairing cancelled");
            }finally{compare=null;approval=null;offer="";refresh();}
            Trust.remember(prefs,ch.secret,name,host,other);
            offer="";seen=SystemClock.elapsedRealtime();log("Paired with "+name);
            setAuto(true);return;
        }
        require(other.equals(prefs.getString("peer","")),"Different peer");
        prefs.edit().putString("address",host).apply();seen=SystemClock.elapsedRealtime();
        // Idle checks exchange only authenticated flags. File events and manual actions always take priority.
        boolean scan=needScan() || (client && !mode.equals("auto"));
        ch.say(scan?"scan":"idle");
        boolean requested="scan".equals(ch.hear());
        if(!scan && !requested){
            if(status.startsWith("Peer unavailable")||status.startsWith("Connection"))status="Connected to "+peer();
            refresh();return;
        }
        if("auto".equals(mode))mode="both";
        hold();
        try{
            Exchange.run(ch,client,mode,this);seen=SystemClock.elapsedRealtime();
            lastFull=seen;
            if(status.startsWith("Peer unavailable")||status.startsWith("Connection")||status.equals("Wrong service")||status.equals("Ready"))
                status="Connected to "+peer();
        }
        finally{if(delayed==null||delayed.isDone())release();}
        watch();refresh();
    }
    String address(){
        String found=discovery.nearby.get(prefs.getString("peer",""));
        return found==null?prefs.getString("address",""):found;
    }
    void automatic(boolean urgent){
        if(!active || !auto() || inSession.get())return;
        if(ip.isEmpty())return;
        if(!urgent && online() && SystemClock.elapsedRealtime()-seen<20000 && !pending())return;
        if(!urgent && SystemClock.elapsedRealtime()-lastAttempt<3500)return;
        try{
            if(!urgent){
                if(!online())discovery.broadcast(true);
                if(online() && second() && !pending() && held.isEmpty())return;
                if(!online() && id.compareTo(prefs.getString("peer",""))>0 && seen==0){
                    worker.schedule(()->{if(!online())automatic(true);},6,TimeUnit.SECONDS);return;
                }
            }
            lastAttempt=SystemClock.elapsedRealtime();
            connect(address(),"",urgent?"both":"auto");
        }catch(Exception e){
            if(urgent && auto() && (e instanceof SocketException || e instanceof EOFException)){
                worker.schedule(()->{if(auto() && (!online()||pending()))automatic(false);},second()?12:7,TimeUnit.SECONDS);
            }
            if(!online())fail(e);
        }
    }
    void screenChanged(){
        if(!auto())return;
        if(dirty || pending() || !held.isEmpty())scheduleScan();
        else if(!online())worker.execute(()->automatic(false));
    }
    void setAuto(boolean enabled){
        prefs.edit().putBoolean("auto",enabled).apply();
        Recovery.schedule(context,enabled);
        Intent i=new Intent(context,Background.class);
        if(enabled){
            try{context.startForegroundService(i);}catch(Exception e){log("Open SavePoint to restart background sync");}
            if(!second() && !online() && pending())scheduleScan();
        }else {context.stopService(i);release();}
        watch();refresh();
    }
}
