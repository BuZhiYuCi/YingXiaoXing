package com.wangshaojie.libretv;

import android.app.*;
import android.content.Context;
import android.net.Uri;
import android.widget.*;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.cache.*;
import androidx.media3.exoplayer.offline.*;
import androidx.media3.exoplayer.offline.DownloadManager;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONObject;

@androidx.media3.common.util.UnstableApi
final class Offline {
    private static SimpleCache cache;
    // Process lifetime, shared by the cache and the index. Never close on Activity exit.
    private static StandaloneDatabaseProvider database;
    static DownloadQueue queue;
    private static DownloadManager manager;
    // Shared ceiling across all episodes; do not multiply the limit per episode.
    private static final ThreadPoolExecutor workers=new ThreadPoolExecutor(
        4,16,30,TimeUnit.SECONDS,new LinkedBlockingQueue<>());
    static { workers.allowCoreThreadTimeOut(true); }
    private static final ExecutorService index=Executors.newSingleThreadExecutor();
    static synchronized DownloadManager manager(Context context){
        if(manager==null){
            Context app=context.getApplicationContext();
            DownloadTraffic.monitor(app,new Store(app).object("preferences").optBoolean("wifiOnly"));
            StandaloneDatabaseProvider db=database=new StandaloneDatabaseProvider(app);
            cache=new SimpleCache(new File(app.getFilesDir(),"offline-v1"),new NoOpCacheEvictor(),db);
            manager=new DownloadManager(app,new DefaultDownloadIndex(db),r->downloader(app,r));
            manager.setMaxParallelDownloads(DownloadQueue.SLOTS);
            manager.setMinRetryCount(5);
            queue=new DownloadQueue(app,manager);manager.addListener(queue);
            manager.addListener(new DownloadManager.Listener(){
                @Override public void onDownloadChanged(DownloadManager m,Download d,Exception error){
                    if(d.isTerminalState()||d.state==Download.STATE_STOPPED)DownloadRate.forget(d.request.id);
                }
                @Override public void onDownloadRemoved(DownloadManager m,Download d){
                    DownloadRate.forget(d.request.id);
                }
            });
        }
        return manager;
    }
    static void recover(Activity a){
        if(!new File(a.getFilesDir(),"offline-v1").exists())return;
        DownloadManager m=manager(a);
        DownloadTraffic.monitor(a,new Store(a).object("preferences").optBoolean("wifiOnly"));
        query(a,jobs->{
            if(a.isFinishing()||a.isDestroyed()||!m.getDownloadsPaused())return;
            for(Download d:jobs)if(DownloadQueue.active(d)){
                try{DownloadService.sendResumeDownloads(a,PlanetService.class,false);}
                catch(RuntimeException ignored){Ui.toast(a,"请打开离线缓存继续下载");}
                break;
            }
        });
    }
    static CacheDataSource.Factory local(Context c){
        manager(c);
        return new CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(null)
            .setCacheWriteDataSinkFactory(null);
    }
    static CacheDataSource.Factory playback(Context context,androidx.media3.datasource.DataSource.Factory upstream){
        return local(context).setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
    }
    static long used(Context c){manager(c);return cache.getCacheSpace();}
    static Catalog.Item item(DownloadRequest r){
        try{return Catalog.Item.from(new JSONObject(new String(r.data,StandardCharsets.UTF_8)));}
        catch(Exception e){Catalog.Item i=new Catalog.Item();i.title="未知影片";i.url=r.uri.toString();return i;}
    }
    static Downloader downloader(Context app,DownloadRequest r){
        android.net.ConnectivityManager network=(android.net.ConnectivityManager)app.getSystemService(Context.CONNECTIVITY_SERVICE);
        boolean unmetered=network!=null&&!network.isActiveNetworkMetered();

        Map<String,String> headers=item(r).headers;
        String ua=headers.remove("User-Agent");
        DefaultHttpDataSource.Factory net=new DefaultHttpDataSource.Factory()
            .setTransferListener(new DownloadRate(r.id))
            .setUserAgent(ua==null?"LibreTV-App/1.0 Android":ua).setDefaultRequestProperties(headers)
            .setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(12000).setReadTimeoutMs(20000);
        DownloadTraffic.Factory adaptive=new DownloadTraffic.Factory(app,workers,net,unmetered);
        Downloader normal=new DefaultDownloaderFactory(new CacheDataSource.Factory().setCache(cache)
            .setUpstreamDataSourceFactory(adaptive),workers).createDownloader(r);
        String path=r.uri.getPath();
        if(unmetered&&path!=null&&path.toLowerCase(Locale.ROOT).endsWith(".mp4")&&r.customCacheKey==null)
            return new ParallelMp4(r.uri,adaptive,cache,workers,normal);
        return normal;
    }
    static long planned(DownloadRequest request){
        try{return new JSONObject(new String(request.data,StandardCharsets.UTF_8)).optLong("plannedBytes",-1);}
        catch(Exception invalid){return -1;}
    }
    static DownloadRequest request(Catalog.Item i){return request(i,null);}
    static DownloadRequest request(Catalog.Item i,Long expected){
        Uri u=Uri.parse(i.url);
        if(i.live||u.getHost()==null||!("https".equalsIgnoreCase(u.getScheme())||"http".equalsIgnoreCase(u.getScheme())))return null;
        String path=String.valueOf(u.getPath()).toLowerCase(Locale.ROOT);
        if(!path.endsWith(".m3u8")&&!path.endsWith(".mp4")&&!path.endsWith(".mpd"))return null;
        JSONObject meta=i.json();meta.remove("summary");
        if(expected!=null&&expected>0)try{meta.put("plannedBytes",expected.longValue());}
        catch(org.json.JSONException ignored){}
        return new DownloadRequest.Builder(i.url,u).setStreamKeys(TrackPlan.keys(i)).setData(meta.toString().getBytes(StandardCharsets.UTF_8)).build();
    }
    // Read completed records off the main thread. Never infer a cache hit from a title.
    static void completed(Activity a,Callback callback){
        DownloadManager m=manager(a);
        index.execute(()->{
            List<Download> ready=new ArrayList<>();
            try(DownloadCursor cursor=m.getDownloadIndex().getDownloads(Download.STATE_COMPLETED)){
                while(cursor.moveToNext())ready.add(cursor.getDownload());
            }catch(Exception error){
                a.runOnUiThread(()->{
                    if(!a.isFinishing()&&!a.isDestroyed())callback.accept(null);
                });
                return;
            }
            a.runOnUiThread(()->{
                if(a.isFinishing()||a.isDestroyed())return;
                Set<String> busy=new HashSet<>();
                for(Download job:m.getCurrentDownloads())busy.add(job.request.id);
                for(int n=ready.size()-1;n>=0;n--)if(busy.contains(ready.get(n).request.id))ready.remove(n);
                callback.accept(ready);
            });
        });
    }
    interface Callback {void accept(List<Download> jobs);}
    static void query(Activity a,Callback callback){
        DownloadManager m=manager(a);
        index.execute(()->{
            List<Download> jobs=new ArrayList<>();
            try(DownloadCursor cur=m.getDownloadIndex().getDownloads()){
                while(cur.moveToNext())jobs.add(cur.getDownload());
            }catch(Exception e){a.runOnUiThread(()->Ui.toast(a,"读取缓存列表失败"));return;}
            a.runOnUiThread(()->{
                if(a.isFinishing()||a.isDestroyed())return;
                for(Download live:m.getCurrentDownloads()){
                    for(int k=jobs.size()-1;k>=0;k--)if(jobs.get(k).request.id.equals(live.request.id))jobs.remove(k);
                    jobs.add(live);
                }
                callback.accept(jobs);
            });
        });
    }
    static List<DownloadRequest> plan(List<Catalog.Item> selected,List<Download> jobs){
        return plan(selected,jobs,Collections.emptyMap());
    }
    static List<DownloadRequest> plan(List<Catalog.Item> selected,List<Download> jobs,Map<String,Long> sizes){
        Set<String> seen=new HashSet<>();
        for(Download j:jobs)if(j.state!=Download.STATE_FAILED)seen.add(j.request.id);
        List<DownloadRequest> pending=new ArrayList<>();
        for(Catalog.Item i:selected){
            DownloadRequest r=request(i,sizes.get(i.url));
            if(r!=null&&seen.add(r.id))pending.add(r);
        }
        return pending;
    }
    private static final ExecutorService estimates=Executors.newSingleThreadExecutor();
    static void enqueue(Activity a,List<Catalog.Item> selected){TrackPlan.begin(a,selected);}
    static void enqueueReady(Activity a,List<Catalog.Item> selected){
        DownloadTraffic.monitor(a,new Store(a).object("preferences").optBoolean("wifiOnly"));
        if(a.getFilesDir().getUsableSpace()<DownloadPlan.RESERVE){Ui.toast(a,"可用空间不足 128 MB，请先释放空间");return;}
        query(a,jobs->{
            List<Catalog.Item> pending=new ArrayList<>();
            for(DownloadRequest request:plan(selected,jobs))pending.add(item(request));
            if(pending.isEmpty()){Ui.toast(a,"已在缓存列表，或线路不支持下载");return;}
            TextView note=Ui.label(a,"正在检查 "+pending.size()+" 集的大小及排队任务…",14,Ui.MUTED);
            Dialog checking=UiDialog.custom(a,"检查下载空间",note,null,null);
            Future<?> task=estimates.submit(()->{
                if(a.isFinishing()||a.isDestroyed())return;
                DownloadPlan.Budget budget=DownloadPlan.batch(pending);
                a.runOnUiThread(()->{
                    if(a.isFinishing()||a.isDestroyed())return;
                    if(!checking.isShowing())return;
                    query(a,current->{
                        if(!checking.isShowing())return;
                        checking.dismiss();review(a,pending,current,budget);
                    });
                });
            });
            checking.setOnDismissListener(d->task.cancel(true));
        });
    }
    private static String size(Activity a,long bytes){
        return android.text.format.Formatter.formatShortFileSize(a,bytes);
    }
    static void review(Activity a,List<Catalog.Item> pending,List<Download> jobs,DownloadPlan.Budget batch){
        long free=a.getFilesDir().getUsableSpace();
        DownloadPlan.Budget queued=DownloadPlan.queued(jobs);
        if(free<DownloadPlan.RESERVE){Ui.message(a,"可用空间不足 128 MiB，请先释放空间");return;}
        long needed=DownloadPlan.add(DownloadPlan.add(batch.bytes,queued.bytes),DownloadPlan.RESERVE);
        String summary="本批 "+pending.size()+" 集  ·  "+size(a,batch.bytes)+(batch.unknown>0?"（另有 "+batch.unknown+" 集未知）":"")+
            "\n排队剩余  ·  "+size(a,queued.bytes)+(queued.unknown>0?"（另有 "+queued.unknown+" 项未知）":"")+
            "\n设备可用  ·  "+size(a,free)+"\n安全预留  ·  128 MiB";
        if(!DownloadPlan.fits(free,queued.bytes,batch.bytes)){
            UiDialog.message(a,"预计空间不足",summary+"\n\n预计还差 "+size(a,needed-free)+"，请减少选集或先释放空间。");return;
        }
        if(batch.unknown+queued.unknown>0){
            UiDialog.confirm(a,"部分大小未知",summary+"\n\n未知部分未计入估算，可能因空间不足中断。"+(DownloadTraffic.waiting()?"当前等待 Wi-Fi，未使用移动数据估算。":""),"取消","仍然排队",()->submit(a,pending,batch));
        }else submit(a,pending,batch);
    }
    private static void submit(Activity a,List<Catalog.Item> selected,DownloadPlan.Budget batch){
        if(a.getFilesDir().getUsableSpace()<DownloadPlan.RESERVE){
            Ui.toast(a,"可用空间不足 128 MB，请先释放空间");return;
        }
        query(a,jobs->{
            if(!DownloadPlan.fits(a.getFilesDir().getUsableSpace(),DownloadPlan.queued(jobs).bytes,batch.bytes)){
                Ui.message(a,"可用空间或排队任务已变化，请重新检查后再下载");return;
            }
            List<DownloadRequest> pending=plan(selected,jobs,batch.sizes);
            if(pending.isEmpty()){Ui.toast(a,"已在缓存列表，或线路不支持下载");return;}
            int added=0;
            try{
                for(DownloadRequest r:pending){
                    DownloadService.sendAddDownload(a,PlanetService.class,r,DownloadTraffic.waiting()?DownloadQueue.WAIT:0,true);
                    added++;
                }
                if(android.os.Build.VERSION.SDK_INT>=33&&a.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
                    a.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},33);
            }catch(RuntimeException e){Ui.toast(a,"已提交 "+added+" 集，请在前台重试剩余任务");return;}
            Ui.toast(a,"已加入 "+added+" 集 · 我的 → 离线缓存"+(added<selected.size()?"（跳过重复或不支持项）":""));
        });
    }
    static void choose(Activity a,List<Catalog.Item> episodes){
        if(episodes.isEmpty()){Ui.toast(a,"请等待剧集加载完成");return;}
        List<Catalog.Item> items=new ArrayList<>(episodes);
        boolean supported=false;
        for(Catalog.Item i:items)if(request(i)!=null){supported=true;break;}
        if(!supported){Ui.toast(a,"请切换为 MP4、M3U8 或 MPD 点播线路");return;}
        String[] names=new String[items.size()];
        for(int k=0;k<names.length;k++)names[k]=items.get(k).title;
        UiDialog.episodes(a,names,checked->{
            List<Catalog.Item> picked=new ArrayList<>();
            for(int k=0;k<checked.length;k++)if(checked[k])picked.add(items.get(k));
            enqueue(a,picked);
        });
    }
}
