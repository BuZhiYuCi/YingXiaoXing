package com.wangshaojie.libretv;

import android.net.Uri;
import androidx.media3.datasource.*;
import androidx.media3.datasource.cache.*;
import androidx.media3.exoplayer.offline.Downloader;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

/** Range reads share Media3's cache, worker budget, progress and cancellation. */
@androidx.media3.common.util.UnstableApi
final class ParallelMp4 implements Downloader {
    private static final Pattern RANGE=Pattern.compile("bytes 0-0/(\\d+)",Pattern.CASE_INSENSITIVE);
    private final Uri uri;
    private final DownloadTraffic.Factory http;
    private final Cache cache;
    private final ExecutorService workers;
    private final Downloader normal;
    private final List<CacheWriter> writers=new CopyOnWriteArrayList<>();
    private volatile boolean cancelled;
    private String tag;
    private long length;
    private long received;

    ParallelMp4(Uri uri,DownloadTraffic.Factory http,Cache cache,ExecutorService pool,Downloader normal){
        this.uri=uri;this.http=http;this.cache=cache;this.workers=pool;this.normal=normal;
    }
    private static String header(DataSource source,String key){
        for(Map.Entry<String,List<String>> e:source.getResponseHeaders().entrySet())
            if(key.equalsIgnoreCase(e.getKey())&&!e.getValue().isEmpty())return e.getValue().get(0).trim();
        return "";
    }
    private boolean eligible(){
        // Old or partial downloads keep the standard Media3 resume path.
        if(!cache.getCachedSpans(uri.toString()).isEmpty())return false;
        DownloadTraffic.Stream probe=http.createDataSource();
        try{
            probe.open(new DataSpec.Builder().setUri(uri).setLength(1).build());
            Matcher matcher=RANGE.matcher(header(probe,"Content-Range"));
            tag=header(probe,"ETag");
            if(probe.getResponseCode()!=206||!matcher.matches()||tag.length()<2||!tag.startsWith("\"")||!tag.endsWith("\""))return false;
            length=Long.parseLong(matcher.group(1));
            return length>=4*1024*1024L&&length<Long.MAX_VALUE/4;
        }catch(IOException|NumberFormatException e){return false;}
        finally{try{probe.close();}catch(IOException ignored){}}
    }
    private final class CheckedSource implements DataSource {
        private final DownloadTraffic.Stream source=http.createDataSource();
        public void addTransferListener(TransferListener listener){source.addTransferListener(listener);}
        public Uri getUri(){return source.getUri();}
        public void close()throws IOException{source.close();}
        public long open(DataSpec spec)throws IOException{
            if(spec.length<=0||cancelled)throw new IOException("Range required");
            long size=source.open(spec.withAdditionalHeaders(Collections.singletonMap("If-Match",tag)));
            String expected="bytes "+spec.position+"-"+(spec.position+spec.length-1)+"/"+length;
            if(source.getResponseCode()!=206||!expected.equalsIgnoreCase(header(source,"Content-Range"))||
                    !tag.equals(header(source,"ETag"))||size!=spec.length){
                source.close();throw new IOException("Range response changed");
            }
            return size;
        }
        public int read(byte[] b,int off,int len)throws IOException{
            if(cancelled)throw new InterruptedIOException();
            return source.read(b,off,len);
        }
    }
    private synchronized void progress(ProgressListener listener,long delta){
        received+=delta;
        if(listener!=null)listener.onProgress(length,received,100f*received/length);
    }
    @Override public void download(ProgressListener listener)throws IOException,InterruptedException{
        if(cancelled)throw new InterruptedException();
        if(!eligible()){if(cancelled)throw new InterruptedException();normal.download(listener);return;}
        CacheDataSource.Factory factory=new CacheDataSource.Factory().setCache(cache)
                .setUpstreamDataSourceFactory(CheckedSource::new);
        List<Future<?>> tasks=new ArrayList<>();
        received=0;
        for(int i=0;i<4;i++){
            long start=length*i/4,end=length*(i+1)/4;
            DataSpec spec=new DataSpec.Builder().setUri(uri).setPosition(start).setLength(end-start).build();
            CacheWriter writer=new CacheWriter(factory.createDataSourceForDownloading(),spec,null,
                    (total,done,added)->progress(listener,added));
            writers.add(writer);
            tasks.add(workers.submit(()->{if(!cancelled)writer.cache();return null;}));
        }
        boolean ok=true,interrupted=false;
        // All writers must have closed before falling back or removing spans.
        for(Future<?> task:tasks){
            for(;;)try{task.get();break;}
            catch(InterruptedException e){interrupted=true;cancel();}
            catch(ExecutionException e){ok=false;break;}
        }
        writers.clear();
        if(cancelled||interrupted)throw new InterruptedException();
        if(ok&&cache.isCached(uri.toString(),0,length)){
            cache.applyContentMetadataMutations(uri.toString(),
                ContentMetadataMutations.setContentLength(new ContentMetadataMutations(),length));
            if(listener!=null)listener.onProgress(length,length,100);
        }else{
            cache.removeResource(uri.toString());
            normal.download(listener);
        }
    }
    @Override public void cancel(){
        cancelled=true;
        for(CacheWriter w:writers)w.cancel();
        normal.cancel();
    }
    @Override public void remove(){normal.remove();}
}
