package com.wangshaojie.libretv;

import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;
import androidx.media3.exoplayer.offline.Download;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/** A single meter per episode across concurrent HTTP transfers. No cache reads. */
@androidx.media3.common.util.UnstableApi
final class DownloadRate implements TransferListener {
    private static final ConcurrentHashMap<String,DownloadRate> meters=new ConcurrentHashMap<>();
    private static final long STEP=250;
    private final long[] stamps=new long[12], bytes=new long[12];
    private final long[] firstByte=new long[12],lastByte=new long[12];
    private long started=-1;
    private static long now(){return System.nanoTime()/1000000L;}

    private final String id;
    DownloadRate(String id){this.id=id;}
    static void forget(String id){meters.remove(id);}
    static long rate(Download job){
        DownloadRate meter=meters.get(job.request.id);
        return job.state==Download.STATE_DOWNLOADING&&meter!=null?meter.sample(now()):0;
    }
    static String total(List<Download> jobs){
        int active=0;long sum=0;
        for(Download job:jobs)if(job.state==Download.STATE_DOWNLOADING){active++;sum+=rate(job);}
        return active==0?"":"总速度 "+format(sum);
    }
    static String format(long rate){
        if(rate>=1048576)return String.format(Locale.ROOT,"%.2f MB/s",rate/1048576d);
        if(rate>=1024)return String.format(Locale.ROOT,"%.1f KB/s",rate/1024d);
        return rate+" B/s";
    }
    synchronized void record(long time,int amount){
        if(started<0)started=time;
        long tick=time/STEP;
        int slot=(int)(tick%bytes.length);
        if(stamps[slot]!=tick){stamps[slot]=tick;bytes[slot]=0;}
        if(amount>0){
            if(bytes[slot]==0)firstByte[slot]=time;
            lastByte[slot]=time;
        }
        bytes[slot]+=amount;
    }
    static long etaRate(Download job){
        DownloadRate meter=meters.get(job.request.id);
        return job.state==Download.STATE_DOWNLOADING&&meter!=null?meter.stable(now()):0;
    }
    synchronized long stable(long time){
        long tick=time/STEP,oldest=time,newest=-1;
        int count=0;
        for(int i=0;i<bytes.length;i++){
            if(bytes[i]<=0||stamps[i]<=tick-bytes.length||stamps[i]>tick)continue;
            oldest=Math.min(oldest,firstByte[i]);newest=Math.max(newest,lastByte[i]);count++;
        }
        return count>=3&&newest-oldest>=1000&&time-newest<=1500?sample(time):0;
    }
    synchronized long sample(long time){
        if(started<0)return 0;
        long first=time/STEP-bytes.length+1,sum=0;
        for(int i=0;i<bytes.length;i++)if(stamps[i]>=first)sum+=bytes[i];
        return sum*1000/Math.max(500,time-Math.max(started,first*STEP));
    }
    @Override public void onTransferInitializing(DataSource s,DataSpec spec,boolean network){
        if(network){meters.put(id,this);record(now(),0);}
    }
    @Override public void onBytesTransferred(DataSource s,DataSpec spec,boolean network,int n){
        if(network)record(now(),n);
    }
    @Override public void onTransferStart(DataSource s,DataSpec spec,boolean network){}
    @Override public void onTransferEnd(DataSource s,DataSpec spec,boolean network){}
}
