package uk.savepoint.local;

import android.net.nsd.*;
import android.content.Context;
import java.net.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

final class Discovery implements NsdManager.DiscoveryListener,NsdManager.RegistrationListener {
    final NsdManager nsd;
    final String id;
    final Map<String,String> nearby=new ConcurrentHashMap<>();
    static final String TYPE="_savepoint._tcp.";
    final Runnable changed;
    volatile DatagramSocket beacon;
    volatile InetAddress local;
    void broadcast(boolean request){
        try{
            InetAddress addr=local;
            for(InterfaceAddress a:NetworkInterface.getByInetAddress(addr).getInterfaceAddresses()){
                if(!addr.equals(a.getAddress())||a.getBroadcast()==null)continue;
                byte[] data=((request?"SP2?":"SP2!")+id).getBytes("US-ASCII");
                beacon.send(new DatagramPacket(data,data.length,a.getBroadcast(),Link.PORT));
            }
        }catch(Exception ignored){}
    }
    void receive(DatagramSocket sock){
        long last=0;
        while(!sock.isClosed())try{
            DatagramPacket p=new DatagramPacket(new byte[64],64);sock.receive(p);
            if(!p.getAddress().isSiteLocalAddress()||p.getPort()!=Link.PORT||p.getAddress().equals(local))continue;
            String t=new String(p.getData(),0,p.getLength(),"US-ASCII");
            if(!t.matches("SP2[?!][0-9a-f]{12}")||t.substring(4).equals(id))continue;
            String addr=p.getAddress().getHostAddress();
            if(nearby.size()<24 && !addr.equals(nearby.put(t.substring(4),addr)))changed.run();
            if(t.charAt(3)=='?' && android.os.SystemClock.elapsedRealtime()-last>1000){
                last=android.os.SystemClock.elapsedRealtime();broadcast(false);
            }
        }catch(Exception e){break;}
    }

    Discovery(Context context,String id,Runnable changed){
        nsd=(NsdManager)context.getSystemService(Context.NSD_SERVICE);
        this.id=id;this.changed=changed;
    }
    void start(){
        try{
            local=Link.lan();
            DatagramSocket sock=new DatagramSocket(Link.PORT);sock.setBroadcast(true);beacon=sock;
            new Thread(()->receive(sock),"Nearby handhelds").start();
            broadcast(true);
        }catch(Exception ignored){}
        NsdServiceInfo s=new NsdServiceInfo();s.setServiceName("SP-"+id);s.setServiceType(TYPE);s.setPort(Link.PORT);
        try{nsd.registerService(s,NsdManager.PROTOCOL_DNS_SD,this);}catch(RuntimeException ignored){}
        try{nsd.discoverServices(TYPE,NsdManager.PROTOCOL_DNS_SD,this);}catch(RuntimeException ignored){}
    }
    void stop(){
        if(beacon!=null)beacon.close();
        try{nsd.stopServiceDiscovery(this);}catch(RuntimeException ignored){}
        try{nsd.unregisterService(this);}catch(RuntimeException ignored){}
        nearby.clear();
    }
    public void onServiceFound(NsdServiceInfo s){
        String name=s.getServiceName();
        if(!name.matches("SP-[0-9a-f]{12}")||name.equals("SP-"+id))return;
        try{nsd.resolveService(s,new NsdManager.ResolveListener(){
            public void onResolveFailed(NsdServiceInfo v,int i){}
            public void onServiceResolved(NsdServiceInfo v){
                InetAddress ip=v.getHost();
                if(v.getPort()==Link.PORT && ip instanceof Inet4Address && ip.isSiteLocalAddress()){
                    nearby.put(name.substring(3),ip.getHostAddress());changed.run();
                }
            }
        });}catch(RuntimeException ignored){}
    }
    public void onServiceLost(NsdServiceInfo s){nearby.remove(s.getServiceName().replaceFirst("^SP-",""));}
    public void onDiscoveryStarted(String t){}
    public void onDiscoveryStopped(String t){}
    public void onStartDiscoveryFailed(String t,int i){}
    public void onStopDiscoveryFailed(String t,int i){}
    public void onRegistrationFailed(NsdServiceInfo s,int i){}
    public void onUnregistrationFailed(NsdServiceInfo s,int i){}
    public void onServiceRegistered(NsdServiceInfo s){}
    public void onServiceUnregistered(NsdServiceInfo s){}
}
