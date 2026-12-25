package com.wangshaojie.libretv;

import android.content.Context;
import androidx.media3.common.*;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.MetadataRetriever;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.TrackGroupArray;
import androidx.media3.exoplayer.offline.Download;
import java.util.*;
import java.util.concurrent.*;
import java.net.*;
import java.io.*;

@androidx.media3.common.util.UnstableApi
final class DownloadPlan {
    static final long RESERVE=128L*1024*1024;
    static boolean fits(long free,long backlog,long estimate){
        return free>=RESERVE&&backlog<=free-RESERVE&&estimate<=free-RESERVE-backlog;
    }
    private static HttpURLConnection connection(Catalog.Item it,String url)throws IOException{
        HttpURLConnection c=Net.open(new URL(url),it.headers,Net.BROWSER_UA,1800,2200);
        c.setRequestProperty("Accept-Encoding","identity");
        return c;
    }
    private static long length(Catalog.Item it,String url)throws IOException{
        if(DownloadTraffic.waiting())return -1;
        HttpURLConnection c=connection(it,url);
        try{
            c.setRequestMethod("HEAD");
            if(c.getResponseCode()==200){
                String size=c.getHeaderField("Content-Length");
                if(size!=null&&Long.parseLong(size)>0)return Long.parseLong(size);
            }
        }finally{c.disconnect();}
        if(DownloadTraffic.waiting()||Thread.currentThread().isInterrupted())return -1;
        c=connection(it,url);
        try{
            c.setRequestProperty("Range","bytes=0-0");
            int status=c.getResponseCode();
            if(status==206){
                String range=c.getHeaderField("Content-Range");
                if(range!=null&&range.matches("bytes 0-0/[0-9]+"))return Long.parseLong(range.substring(range.indexOf('/')+1));
            }
            if(status==200&&c.getHeaderField("Content-Length")!=null)return Long.parseLong(c.getHeaderField("Content-Length"));
            return -1;
        }finally{c.disconnect();}
    }
    static long dashSize(Catalog.Item it,TrackPlan plan){
        List<StreamKey> keys=TrackPlan.keys(it);
        if(plan.durationMs<=0)return -1;
        long bitrate=0;int matches=0;
        for(List<TrackPlan.Pick> group:Arrays.asList(plan.video,plan.audio))
            for(TrackPlan.Pick pick:group)if(keys.isEmpty()||keys.contains(pick.key)){
                if(pick.bitrate<=0)return -1;
                bitrate+=pick.bitrate;matches++;
            }
        return (keys.isEmpty()||matches==keys.size())&&bitrate>0?(long)Math.ceil(bitrate*(double)plan.durationMs/8000d):-1;
    }
    static long estimate(Catalog.Item it){
        if(DownloadTraffic.waiting()||Thread.currentThread().isInterrupted())return -1;
        try{
            String path=new URL(it.url).getPath().toLowerCase(Locale.ROOT);
            if(path.endsWith(".mp4"))return length(it,it.url);
            if(path.endsWith(".mpd"))return dashSize(it,TrackPlan.inspect(it));
            if(!path.endsWith(".m3u8"))return -1;
            List<StreamKey> keys=TrackPlan.keys(it);
            if(keys.isEmpty()){
                long plain=playlist(it);if(plain!=-2)return plain;
            }
            TrackPlan plan=TrackPlan.inspect(it);
            int matched=0;long total=0;
            for(List<TrackPlan.Pick> group:Arrays.asList(plan.video,plan.audio))
                for(TrackPlan.Pick pick:group)if(keys.isEmpty()||keys.contains(pick.key)){
                    Catalog.Item child=DownloadCompare.child(it,pick.media);
                    long bytes=child==null?-1:playlist(child);
                    if(bytes<=0)return -1;
                    total=add(total,bytes);matched++;
                }
            return matched>0&&(keys.isEmpty()||matched==keys.size())?total:-1;
        }catch(Exception unavailable){return -1;}
    }
    private static long playlist(Catalog.Item it){
        if(DownloadTraffic.waiting()||Thread.currentThread().isInterrupted())return -1;
        try{
            HttpURLConnection c=connection(it,it.url);
            try{
                if(c.getResponseCode()!=200)return -1;
                List<String> parts=new ArrayList<>();boolean end=false;
                try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                    byte[] buf=new byte[8192];long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(4);
                    for(int n;(n=in.read(buf))!=-1;){
                        if(out.size()+n>262144||Thread.currentThread().isInterrupted()||System.nanoTime()>until||DownloadTraffic.waiting())return -1;
                        out.write(buf,0,n);
                    }
                    for(String line:out.toString("UTF-8").split("\n")){
                        line=line.trim();
                        if(line.startsWith("#EXT-X-STREAM-INF"))return -2;
                        if(line.startsWith("#EXT-X-BYTERANGE"))return -1;
                        if(line.startsWith("#EXT-X-ENDLIST"))end=true;
                        if(!line.isEmpty()&&!line.startsWith("#"))parts.add(line);
                    }
                }
                if(!end||parts.isEmpty())return -1;
                String u=Catalog.httpUrl(parts.get(parts.size()/2),it.url);
                if(u==null||!new URL(u).getHost().equalsIgnoreCase(new URL(it.url).getHost()))return -1;
                long sample=length(it,u);
                return sample>0&&sample<Long.MAX_VALUE/parts.size()?sample*parts.size():-1;
            }finally{c.disconnect();}
        }catch(Exception ignored){return -1;}
    }
    static long add(long a,long b){return a+Math.min(Long.MAX_VALUE-a,b);}
    static final class Budget {
        final Map<String,Long> sizes=new HashMap<>();
        long bytes;
        int unknown;
        void include(long n){if(n<=0)unknown++;else bytes=add(bytes,n);}
    }
    static Budget queued(List<Download> jobs){
        Budget b=new Budget();
        for(Download d:jobs)if(DownloadQueue.active(d)){
            long done=Math.max(0,d.getBytesDownloaded());
            long total=OfflineActivity.total(d,done);
            if(total<=0)b.unknown++;
            else b.bytes=add(b.bytes,Math.max(0,total-done));
        }
        return b;
    }
    static Budget batch(List<Catalog.Item> picked){
        Budget b=new Budget();
        if(picked.isEmpty())return b;
        if(DownloadTraffic.waiting()){b.unknown=picked.size();return b;}
        ExecutorService pool=Executors.newFixedThreadPool(Math.min(3,picked.size()));
        CompletionService<Long> tasks=new ExecutorCompletionService<>(pool);
        Map<Future<Long>,String> urls=new IdentityHashMap<>();
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(18);
        int pending=picked.size();
        try{
            for(Catalog.Item it:picked)urls.put(tasks.submit(()->estimate(it)),it.url);
            while(pending>0&&!DownloadTraffic.waiting()){
                Future<Long> result=tasks.poll(Math.max(0,end-System.nanoTime()),TimeUnit.NANOSECONDS);
                if(result==null)break;
                try{
                    long size=result.get();b.include(size);
                    if(size>0)b.sizes.put(urls.get(result),size);
                }catch(ExecutionException error){b.unknown++;}
                pending--;
            }
        }catch(InterruptedException e){Thread.currentThread().interrupt();}
        finally{pool.shutdownNow();}
        b.unknown+=pending;return b;
    }
    static String profile(TrackGroupArray groups){
        Set<String> video=new TreeSet<>(),audio=new TreeSet<>();
        for(int g=0;g<groups.length;g++){
            TrackGroup group=groups.get(g);
            for(int n=0;n<group.length;n++){
                Format f=group.getFormat(n);
                if(group.type==C.TRACK_TYPE_VIDEO){
                    if(f.width<=0||f.height<=0)return "";
                    video.add(f.width+"×"+f.height);
                }else if(group.type==C.TRACK_TYPE_AUDIO)audio.add(String.valueOf(f.language));
            }
        }
        if(video.size()!=1)return "";
        return video.iterator().next()+" "+audio;
    }
    static String identify(Context context,Catalog.Item item){
        if(DownloadTraffic.waiting())return "";
        DefaultHttpDataSource.Factory net=new DefaultHttpDataSource.Factory().setDefaultRequestProperties(item.headers)
            .setUserAgent(Net.BROWSER_UA).setConnectTimeoutMs(2500).setReadTimeoutMs(3000);
        Future<TrackGroupArray> task=MetadataRetriever.retrieveMetadata(new DefaultMediaSourceFactory(net),MediaItem.fromUri(item.url));
        try{return profile(task.get(5,TimeUnit.SECONDS));}
        catch(InterruptedException e){Thread.currentThread().interrupt();return "";}
        catch(Exception unsupported){return "";}
        finally{task.cancel(true);}
    }
    static boolean faster(String original,String candidate,long before,long after){
        return !original.isEmpty()&&original.equals(candidate)&&before>0&&after>before*1.15;
    }
    static List<Catalog.Item> alternatives(Catalog.Item it,Collection<List<Catalog.Item>> routes){
        List<Catalog.Item> result=new ArrayList<>();Set<String> seen=new HashSet<>();seen.add(it.url);
        for(List<Catalog.Item> route:routes){
            int at=Rules.matching(it,route);
            if(at<0)continue;
            Catalog.Item c=route.get(at);
            if(Rules.sameEpisode(it,c)&&Offline.request(c)!=null&&seen.add(c.url))result.add(c);
            if(result.size()==3)break;
        }
        return result;
    }
}
