package com.wangshaojie.libretv;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadManager;
import org.json.JSONArray;
import java.util.*;

@androidx.media3.common.util.UnstableApi
final class DownloadQueue implements DownloadManager.Listener {
    // Not the user's pause code (1). Only this reason may be cleared by the queue.
    static final int WAIT=38;
    static final int SLOTS=2;
    private final Store store;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final DownloadManager manager;
    private final Runnable update=this::balance;
    DownloadQueue(Context c,DownloadManager m){store=new Store(c);manager=m;}
    static boolean active(Download d){
        return d.state==Download.STATE_QUEUED||d.state==Download.STATE_DOWNLOADING||
            (d.state==Download.STATE_STOPPED&&d.stopReason==WAIT);
    }
    private List<Download> ordered(Collection<Download> input){
        JSONArray order=store.array("taskOrder");
        Map<String,Integer> rank=new HashMap<>();
        for(int k=0;k<order.length();k++)rank.put(order.optString(k),k);
        List<Download> jobs=new ArrayList<>(input);
        Collections.sort(jobs,(a,b)->{
            if(active(a)!=active(b))return active(a)?-1:1;
            if(active(a)){
                int x=rank.containsKey(a.request.id)?rank.get(a.request.id):Integer.MAX_VALUE;
                int y=rank.containsKey(b.request.id)?rank.get(b.request.id):Integer.MAX_VALUE;
                if(x!=y)return Integer.compare(x,y);
            }
            return Long.compare(a.startTimeMs,b.startTimeMs);
        });
        return jobs;
    }
    void sort(List<Download> list){
        List<Download> sorted=ordered(list);list.clear();list.addAll(sorted);
    }
    private void persist(List<Download> list){
        JSONArray ids=new JSONArray();
        for(Download d:list)if(active(d))ids.put(d.request.id);
        if(!ids.toString().equals(store.array("taskOrder").toString()))store.put("taskOrder",ids);
    }
    void move(List<Download> list,int from,int to){
        if(from<0||to<0||from>=list.size()||to>=list.size()||!active(list.get(from))||!active(list.get(to)))return;
        list.add(to,list.remove(from));persist(list);schedule();
    }
    void schedule(){main.removeCallbacks(update);main.postDelayed(update,80);}
    private void balance(){
        if(!manager.isInitialized())return;
        List<Download> list=ordered(manager.getCurrentDownloads());
        if(!DownloadTraffic.waiting()&&store.array("taskOrder").length()==0){
            boolean stranded=false;for(Download d:list)if(d.stopReason==WAIT)stranded=true;
            if(!stranded)return;
        }
        persist(list);
        int index=0;
        for(Download d:list){
            if(!active(d))continue;
            int desired=!DownloadTraffic.waiting()&&index++<SLOTS?0:WAIT;
            if(d.stopReason!=desired)manager.setStopReason(d.request.id,desired);
        }
    }
    @Override public void onInitialized(DownloadManager m){schedule();}
    @Override public void onDownloadChanged(DownloadManager m,Download d,Exception e){schedule();}
    @Override public void onDownloadRemoved(DownloadManager m,Download d){schedule();}
}
