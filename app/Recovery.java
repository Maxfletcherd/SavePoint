package uk.savepoint.local;

import android.app.job.*;
import android.content.*;
import java.util.concurrent.TimeUnit;

/** A system-owned fallback if memory pressure kills the connection and its sticky restart. */
public final class Recovery extends JobService {
    static final int ID=45832;
    static void schedule(Context c,boolean on){
        JobScheduler jobs=c.getSystemService(JobScheduler.class);
        if(!on){jobs.cancel(ID);return;}
        if(jobs.getPendingJob(ID)==null){
            JobInfo job=new JobInfo.Builder(ID,new ComponentName(c,Recovery.class))
                    .setPersisted(true).setPeriodic(15*60*1000L).build();
            jobs.schedule(job);
        }
    }
    volatile JobParameters current;
    @Override public boolean onStartJob(JobParameters params){
        Link link=Link.get(this);
        if(!link.auto()||Background.running)return false;
        current=params;
        link.doTask(()->{
            if(current!=params || !link.auto())return;
            link.log("Resuming after interruption");
            link.start();
            link.rescan();
            link.automatic(true);
        });
        link.worker.schedule(()->{
            if(current==params){
                current=null;
                if(!Background.running && link.update==null)link.stop();
                jobFinished(params,false);
            }
        },60,TimeUnit.SECONDS);
        return true;
    }
    @Override public boolean onStopJob(JobParameters params){
        current=null;Link link=Link.get(this);
        link.doTask(()->{if(!Background.running && link.update==null)link.stop();});
        return false;
    }
}
