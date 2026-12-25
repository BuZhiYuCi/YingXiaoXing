package com.wangshaojie.libretv;

import android.app.job.*;
import android.content.*;
import android.os.*;
import java.util.*;
import java.util.concurrent.*;

@androidx.media3.common.util.UnstableApi
public final class ShelfJob extends JobService {
    static final int ID=19703;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Probe.Session active;
    private Future<?> task;

    static boolean configure(Context context,Store store){
        try{
            JobScheduler jobs=(JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if(jobs==null)return false;
            if(!ShelfUpdates.enabled(store)){jobs.cancel(ID);return true;}
            ComponentName component=new ComponentName(context,ShelfJob.class);
            for(JobInfo job:jobs.getAllPendingJobs())
                if(job.getId()==ID&&component.equals(job.getService())&&job.isPeriodic()
                        &&job.getIntervalMillis()==ShelfUpdates.PERIOD&&job.getNetworkType()==JobInfo.NETWORK_TYPE_UNMETERED)return true;
            JobInfo request=new JobInfo.Builder(ID,component)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                .setPeriodic(ShelfUpdates.PERIOD).build();
            return jobs.schedule(request)==JobScheduler.RESULT_SUCCESS;
        }catch(RuntimeException denied){return false;}
    }
    @Override public boolean onStartJob(JobParameters params){
        Store store=new Store(this);
        if(!ShelfUpdates.enabled(store)||active!=null)return false;
        Probe.Session session=new Probe.Session();active=session;
        task=worker.submit(()->{
            try{
                long end=System.nanoTime()+TimeUnit.MINUTES.toNanos(2);
                List<Catalog.Item> queue=ShelfUpdates.pending(store,false,System.currentTimeMillis());
                if(queue.isEmpty())return;
                int offset=store.object("shelfCursor").optInt("offset",0);
                int start=Math.max(0,offset)%queue.size();
                int n=0;
                for(;n<Math.min(24,queue.size())&&System.nanoTime()<end;n++){
                    if(session.cancelled()||!ShelfUpdates.enabled(store))return;
                    Catalog.Item item=queue.get((start+n)%queue.size());
                    if(!ShelfUpdates.eligible(store,item))continue;
                    long time=System.currentTimeMillis();
                    String latest=ShelfUpdates.fetch(item,session);
                    if(!latest.isEmpty())main.post(()->{
                        if(active==session)ShelfUpdates.apply(store,item,latest,time,false);
                    });
                }
                final int next=(start+n)%queue.size();
                main.post(()->{
                    if(active==session)try{store.putObject("shelfCursor",new org.json.JSONObject().put("offset",next));}
                    catch(org.json.JSONException ignored){}
                });
            }finally{
                main.post(()->{
                    if(active!=session)return;
                    active=null;task=null;session.cancel();
                    if(params!=null)jobFinished(params,false);
                });
            }
        });
        return true;
    }
    private void stop(){
        if(active!=null){active.cancel();active=null;}
        if(task!=null){task.cancel(true);task=null;}
    }
    @Override public boolean onStopJob(JobParameters params){stop();return false;}
    @Override public void onDestroy(){stop();worker.shutdownNow();super.onDestroy();}
}
