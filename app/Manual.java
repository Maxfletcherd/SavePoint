package uk.savepoint.local;

import android.app.*;
import android.os.Bundle;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.view.*;
import android.widget.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Typeface;
import android.text.InputType;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.zip.*;
import java.text.SimpleDateFormat;

public class Manual extends Activity {
    static final int MINT=0xffa1f8ce, PAPER=0xfff4f9fa, MUTED=0xffacc0c7, BG=0xff0c161b, PANEL=0xff192a32;
    LinearLayout page;
    TextView status;
    EditText host, pin;
    Button stop;
    File export;
    volatile ServerSocket listener;
    volatile Socket peer;
    volatile boolean cancelled;
    boolean busy;
    int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    GradientDrawable shape(int c){
        GradientDrawable g=new GradientDrawable(); g.setCornerRadius(dp(16)); g.setColor(c); return g;
    }
    <T extends View> T add(T v){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.bottomMargin=dp(10); page.addView(v,p);return v;
    }
    TextView label(String s,int size,int colour){
        TextView t=add(new TextView(this));t.setText(s);t.setTextSize(size);t.setTextColor(colour);
        if(colour!=MUTED)t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    Button button(String s,boolean bright,Runnable action){
        Button b=add(new Button(this));b.setAllCaps(false);b.setText(s);b.setTextSize(16);
        b.setTextColor(bright?BG:PAPER);b.setMinHeight(dp(52));
        b.setBackground(shape(bright?MINT:PANEL));
        b.setOnFocusChangeListener((v,focus)->{
            GradientDrawable g=shape(bright?MINT:PANEL);
            if(focus)g.setStroke(dp(3),0xffffb956);v.setBackground(g);
        });
        b.setOnClickListener(v->{if(!busy||v==stop)action.run();});return b;
    }
    EditText field(String hint){
        EditText e=add(new EditText(this));e.setSingleLine();e.setHint(hint);
        e.setTextColor(PAPER);e.setHintTextColor(MUTED);e.setBackground(shape(PANEL));
        e.setPadding(dp(16),dp(14),dp(16),dp(14));return e;
    }
    public void onCreate(Bundle saved){
        super.onCreate(saved);
        ScrollView scroll=new ScrollView(this); scroll.setBackgroundColor(BG);
        scroll.setOnApplyWindowInsetsListener((v,w)->{
            v.setPadding(w.getSystemWindowInsetLeft(),w.getSystemWindowInsetTop(),w.getSystemWindowInsetRight(),w.getSystemWindowInsetBottom());return w;
        });
        page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(24),dp(18),dp(24),dp(28));scroll.addView(page);setContentView(scroll);
        label("SAVEPOINT    /    LOCAL WI-FI",13,MINT).setLetterSpacing(.13f);
        status=label("Close the game on both handhelds. Connect both to the same Wi-Fi.",17,PAPER);
        status.setTextIsSelectable(true);

        stop=button("Cancel transfer",false,this::cancel);stop.setVisibility(View.GONE);
        label("Share from this device",23,PAPER);
        label("Choose one game's save folder or a save ZIP. Keep this screen open.",15,MUTED);
        button("Share save folder",true,()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),1));
        button("Share ZIP",false,()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),2));
        label("Fetch from another device",23,PAPER);
        host=field("Sender IP address");host.setInputType(InputType.TYPE_CLASS_PHONE);
        host.setText(getSharedPreferences("Main",0).getString("ip",""));
        pin=field("One-time code");pin.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        button("Fetch save",true,this::fetch);
        button("Received saves",false,this::history);
        label("After fetching, save the ZIP to Downloads. In Peanuts Native open the matching game's Saves tab and choose Import save.",15,MUTED);
    }
    interface Job {void run() throws Exception;}
    void message(String text){runOnUiThread(()->{status.setText(text);((ScrollView)page.getParent()).smoothScrollTo(0,0);});}
    void work(Job job){
        if(busy)return;
        busy=true;cancelled=false;stop.setVisibility(View.VISIBLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        new Thread(()->{
            try{job.run();}
            catch(Exception e){message(cancelled?"Cancelled.": "Transfer stopped. "+(e.getMessage()==null?"Check the IP, code and Wi-Fi.":e.getMessage()));}
            finally{
                listener=null;peer=null;
                runOnUiThread(()->{busy=false;stop.setVisibility(View.GONE);getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);});
            }
        }).start();
    }
    void cancel(){
        cancelled=true;
        try{ServerSocket l=listener;if(l!=null)l.close();}catch(Exception ignored){}
        try{Socket s=peer;if(s!=null)s.close();}catch(Exception ignored){}
        message("Cancelled.");
    }
    protected void onDestroy(){cancel();super.onDestroy();}
    protected void onActivityResult(int req,int result,Intent intent){
        super.onActivityResult(req,result,intent);
        if(result!=RESULT_OK||intent==null||intent.getData()==null)return;
        Uri uri=intent.getData();
        if(req==3){
            File f=export;
            if(f==null){history();return;}
            work(()->{
                try(InputStream in=new FileInputStream(f); OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
                    copy(in,out,new int[1]);
                }
                message("ZIP saved. In Peanuts Native choose the matching game, then Saves → Import save.");
            });
        }else work(()->share(uri,req==1));
    }
    void copy(InputStream in,OutputStream out,int[] count)throws IOException{
        byte[] block=new byte[32768];int n;
        while((n=in.read(block))!=-1){
            if(cancelled)throw new IOException("Cancelled");
            if((count[0]+=n)>Wire.LIMIT)throw new IOException("32 MiB test limit exceeded");
            out.write(block,0,n);
        }
    }
    void safe(String name)throws IOException{
        if(name==null||name.isEmpty()||name.equals(".")||name.equals("..")||name.contains("/")||name.contains("\\")||name.indexOf(0)>=0||name.contains(":"))throw new IOException("Unsafe filename");
    }
    void pack(Uri root,String id,String prefix,ZipOutputStream zip,int[] count,int depth)throws Exception{
        if(depth>24)throw new IOException("Too many subfolders");
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(root,id);
        try(Cursor c=getContentResolver().query(children,new String[]{Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE},null,null,null)){
            if(c==null)throw new IOException("Cannot list folder");
            while(c.moveToNext()){
                if(++count[1]>2048)throw new IOException("Pick a single game");
                String child=c.getString(0),name=c.getString(1);safe(name);
                if(Document.MIME_TYPE_DIR.equals(c.getString(2)))pack(root,child,prefix+name+"/",zip,count,depth+1);
                else{
                    zip.putNextEntry(new ZipEntry(prefix+name));
                    try(InputStream in=getContentResolver().openInputStream(DocumentsContract.buildDocumentUriUsingTree(root,child))){
                        copy(in,zip,count);
                    }
                    zip.closeEntry();
                }
            }
            if(c.getExtras().getBoolean(DocumentsContract.EXTRA_LOADING,false))throw new IOException("Folder still loading");
        }
    }
    void validate(byte[] bytes)throws Exception{
        int[] count=new int[1]; int files=0,entries=0;
        Set<String> names=new HashSet<>();
        try(ZipInputStream in=new ZipInputStream(new ByteArrayInputStream(bytes))){
            ZipEntry e;
            while((e=in.getNextEntry())!=null){
                String path=e.getName();
                if(++entries>2048||path.isEmpty()||path.startsWith("/")||!names.add(path.toLowerCase(Locale.ROOT)))throw new IOException("Invalid ZIP entries");
                for(String part:path.split("/"))safe(part);
                copy(in,new OutputStream(){public void write(int b){} public void write(byte[] b,int i,int n){}},count);
                if(!e.isDirectory())files++;
            }
        }
        if(files==0||count[0]==0)throw new IOException("No save data found");
    }
    InetAddress lan()throws Exception{
        for(NetworkInterface net:Collections.list(NetworkInterface.getNetworkInterfaces())){
            if(!net.isUp()||net.isLoopback())continue;
            for(InetAddress a:Collections.list(net.getInetAddresses())){
                if(a instanceof Inet4Address && a.isSiteLocalAddress() && net.getName().startsWith("wlan"))return a;
            }
        }
        throw new IOException("Join Wi-Fi with a private IPv4 address first.");
    }
    void share(Uri uri,boolean folder)throws Exception{
        message("Preparing save…");
        InetAddress ip=lan();
        ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        if(folder){
            try(ZipOutputStream zip=new ZipOutputStream(buffer)){
                pack(uri,DocumentsContract.getTreeDocumentId(uri),"",zip,new int[2],0);
            }
        }else try(InputStream in=getContentResolver().openInputStream(uri)){copy(in,buffer,new int[1]);}
        byte[] data=buffer.toByteArray();
        if(data.length>Wire.LIMIT)throw new IOException("Archive exceeds 32 MiB");
        validate(data);
        String code=Wire.code();
        try(ServerSocket server=new ServerSocket()){
            listener=server;
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(ip,Wire.PORT),1);
            long until=android.os.SystemClock.elapsedRealtime()+180000;
            String info=ip.getHostAddress()+"\n"+code.replaceAll("(.{4})","$1 ").trim()+"\nEnter on the other handheld within 3 minutes.";
            message(info);
            for(int i=0;i<5&&!cancelled;i++){
                long left=until-android.os.SystemClock.elapsedRealtime();
                if(left<=0)break;
                server.setSoTimeout((int)left);
                Socket client=server.accept();
                try(Socket s=client){
                    peer=s;s.setSoTimeout(15000);
                    Wire.send(s.getInputStream(),s.getOutputStream(),code,data);
                    message("Transfer received. Finish importing on the other device.");return;
                }catch(IOException e){if(!cancelled)message(info+"\nCheck code and retry.");}
            }
            if(!cancelled)throw new IOException("Start sharing again for a new code.");
        }
    }
    void fetch(){
        String ip=host.getText().toString().trim();
        String key=pin.getText().toString().replaceAll("[ -]","").toUpperCase(Locale.ROOT);
        if(!ip.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")||!key.matches("[0-9A-F]{20}")){
            message("Enter the displayed IPv4 address and all 20 code characters.");return;
        }
        work(()->{
            message("Connecting to "+ip+"…");
            InetAddress addr=InetAddress.getByName(ip);
            if(!addr.isSiteLocalAddress())throw new IOException("Use a private Wi-Fi address");
            byte[] bytes;
            try(Socket s=new Socket()){
                peer=s;s.bind(new InetSocketAddress(lan(),0));
                s.connect(new InetSocketAddress(addr,Wire.PORT),7000);s.setSoTimeout(30000);
                bytes=Wire.fetch(s.getInputStream(),s.getOutputStream(),key);
            }
            validate(bytes);
            File temp=File.createTempFile("incoming",".part",getCacheDir());
            try(FileOutputStream out=new FileOutputStream(temp)){out.write(bytes);out.getFD().sync();}
            File f=new File(getFilesDir(),"SavePoint-"+new SimpleDateFormat("yyyyMMdd-HHmmss-SSS",Locale.UK).format(new Date())+".zip");
            if(!temp.renameTo(f))throw new IOException("Cannot store ZIP");
            getSharedPreferences("Main",0).edit().putString("ip",ip).apply();
            message("Received and checked. Choose a local folder to export the ZIP.");
            runOnUiThread(()->{pin.setText("");if(!isDestroyed())save(f);});
        });
    }
    void save(File f){
        export=f;
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip")
            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,f.getName()),3);
    }
    void history(){
        File[] files=getFilesDir().listFiles((d,n)->n.endsWith(".zip"));
        if(files==null||files.length==0){message("No received saves yet.");return;}
        Arrays.sort(files,Collections.reverseOrder());
        String[] names=new String[files.length];
        for(int i=0;i<files.length;i++)names[i]=files[i].getName()+"  ·  "+((files[i].length()+1023)/1024)+" KB";
        new AlertDialog.Builder(this).setTitle("Export a received save").setItems(names,(d,i)->save(files[i])).setNegativeButton("Close",null).show();
    }
}
