package uk.savepoint.local;

import java.util.*;
import static uk.savepoint.local.Snapshot.*;

/** Send only requested versions. Receipt follows the durable commit or conflict record. */
final class Exchange {
    interface Library {
        Vault open(String game) throws Exception;
        List<String> enabled();
        void event(String game,String status);
    }
    static String send(Channel channel,Vault v) throws Exception {
        Revision h=v.scanLocal();
        channel.send(h==null?new byte[0]:h.encode());
        String reply=channel.hear();
        if("GET".equals(reply)){
            Transfer.send(channel,v.archive(h));
            reply=channel.hear();
        }
        if("Received".equals(reply)||"Current".equals(reply)){
            require(h!=null,"Unexpected receipt");v.ack(h.id);
        }
        return "Received".equals(reply)?"Sent":reply;
    }
    static String receive(Channel channel,Vault v)throws Exception{
        byte[] bytes=channel.get(24000);
        Revision local=v.scanLocal(),other=v.conflict();
        String answer;
        if(bytes.length==0)answer="Empty";
        else {
            Revision remote=Revision.decode(bytes);
            if(local!=null && local.id.equals(remote.id)){
                require(local.hash.equals(remote.hash),"Version mismatch");
                v.ack(local.id);answer="Current";
            }else if(local!=null && local.follows(remote))answer="Behind";
            else if(v.busy)answer="Game running";
            else if(v.readOnly)answer="Read only";
            else if(other!=null && other.id.equals(remote.id))answer="Conflict";
            else if(local!=null && local.hash.equals(remote.hash) && other==null){
                answer=v.receive(remote,v.archive(local));
                if("Received".equals(answer))answer="Current";
            }
            else {
                channel.say("GET");
                answer=v.receive(remote,Transfer.fetch(channel,v.home));
            }
        }
        channel.say(answer);
        return answer;
    }
    static void run(Channel c,boolean client,String mode,Library lib)throws Exception {
        if(client)c.say(mode);else mode=c.hear();
        require(mode.matches("both|send|fetch"),"Unexpected operation");
        List<String> ids=new ArrayList<>(lib.enabled());
        Collections.sort(ids);
        c.say(String.join(",",ids));
        ids.retainAll(Arrays.asList(c.hear().split(",")));
        for(String id:ids){
            Vault v=lib.open(id);
            String ready="Ready";
            try{v.scanLocal();}catch(java.io.IOException e){ready="Held";lib.event(id,e.getMessage());}
            c.say(ready);
            String result=c.hear();
            if(!"Ready".equals(ready))continue;
            if(!"Ready".equals(result)){lib.event(id,"Peer busy");continue;}
            if(!mode.equals("fetch"))lib.event(id,client?send(c,v):receive(c,v));
            if(!mode.equals("send"))lib.event(id,client?receive(c,v):send(c,v));
        }
        c.say("OK");require("OK".equals(c.hear()),"Interrupted");
    }
}
