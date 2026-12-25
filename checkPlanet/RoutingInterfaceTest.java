package com.wangshaojie.libretv;

import static org.junit.Assert.*;
import android.app.Application;
import android.net.*;
import android.os.Looper;
import androidx.media3.exoplayer.offline.*;
import androidx.media3.exoplayer.source.preload.DefaultPreloadManager;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.lang.reflect.Method;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=android.app.Application.class)
public class RoutingInterfaceTest {
    Application app=RuntimeEnvironment.getApplication();
    private Catalog.Item ep(String source,int n){
        Catalog.Item i=new Catalog.Item();i.title="Demo · 第"+n+"集";i.year="2026";i.line="main";
        i.source="https://"+source+".example.org";i.url=i.source+"/"+n+".mp4";i.vodId="7";return i;
    }
    @Test public void rememberAndDemote()throws Exception{
        Store store=new Store(app);Catalog.Item slow=ep("slow",1),fast=ep("fast",1);
        RouteStats r=new RouteStats(store);r.observe(slow,1,5200,78000,0);r.observe(fast,1,400,1800000,0);
        List<Catalog.Item> list=Arrays.asList(ep("slow",2),ep("fast",2));new RouteStats(store).rank(list);
        assertEquals(fast.source,list.get(0).source);
        Catalog.Item other=ep("fast",1);other.title="Other · 第1集";
        assertTrue(r.score(fast)>r.score(other));
        for(int n=0;n<3;n++)r.observe(fast,-1,0,0,1);
        assertTrue(r.score(slow)>r.score(fast));
        store.putObject("preferences",new JSONObject().put("incognito",true));
        String before=store.object("routeStats").toString();
        r.observe(slow,1,132,6000000,0);
        assertEquals(before,store.object("routeStats").toString());
    }
    @Test public void stalledOnlyWhileWaiting(){
        RouteStats.Stall s=new RouteStats.Stall();
        assertEquals(0,s.update(true,true,0));assertEquals(0,s.update(true,true,4900));
        assertEquals(1,s.update(true,true,5000));assertEquals(0,s.update(false,true,9900));
        assertEquals(0,s.update(true,true,10000));assertEquals(1,s.update(true,true,15100));
        assertEquals(2,s.update(true,true,20000));assertEquals(0,s.update(true,true,25000));
        s.reset();assertEquals(0,s.update(true,false,30000));assertEquals(1,s.update(true,false,35000));
        assertEquals(0,s.update(true,false,45000));
    }
    @Test public void budgetRespondsToThrottle(){
        DownloadTraffic.Budget b=new DownloadTraffic.Budget();
        assertEquals(10,b.configure(true));
        for(int n=0;n<12;n++)b.sample(100*n,100000,110,false);
        assertEquals(16,b.size);
        assertEquals(8,b.sample(1300,0,70,true));
        for(int n=0;n<20;n++)b.sample(1400+n*100,150000,100,false);
        assertEquals(8,b.size);
        for(int n=0;n<4;n++)b.sample(10000+n*100,100000,108,false);
        assertEquals(10,b.size);assertEquals(5,b.sample(11000,80000,7000,false));
        assertEquals(4,b.configure(false));
    }
    private void network(int type){
        ConnectivityManager cm=(ConnectivityManager)app.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
        Shadows.shadowOf(cm).setActiveNetworkInfo(org.robolectric.shadows.ShadowNetworkInfo.newInstance(
            NetworkInfo.DetailedState.CONNECTED,type,0,true,true));
        DownloadTraffic.refresh(app);
    }
    private void ticks()throws Exception{
        for(int k=0;k<10;k++){Shadows.shadowOf(Looper.getMainLooper()).idleFor(150,TimeUnit.MILLISECONDS);Thread.sleep(25);}
    }
    @Test public void wifiRestoresOnlyActiveSlots()throws Exception{
        androidx.media3.database.StandaloneDatabaseProvider db=new androidx.media3.database.StandaloneDatabaseProvider(app);
        DownloadManager m=new DownloadManager(app,new DefaultDownloadIndex(db,"WifiTest"),r->{throw new AssertionError("no network");});
        DownloadQueue queue=new DownloadQueue(app,m);m.addListener(queue);
        DownloadQueue old=Offline.queue;Offline.queue=queue;
        try{
            m.pauseDownloads();network(ConnectivityManager.TYPE_MOBILE);DownloadTraffic.monitor(app,true);
            assertTrue(DownloadTraffic.waiting());
            for(int n=1;n<=4;n++)m.addDownload(Offline.request(ep("a",n)),n==4?1:0);
            for(int n=0;n<160&&m.getCurrentDownloads().size()!=4;n++){
                Shadows.shadowOf(Looper.getMainLooper()).idle();Thread.sleep(25);
            }
            ticks();
            List<Download> rows=new ArrayList<>(m.getCurrentDownloads());queue.sort(rows);
            assertEquals(4,rows.size());
            for(int n=0;n<3;n++)assertEquals(DownloadQueue.WAIT,rows.get(n).stopReason);
            String first=rows.get(2).request.id;
            queue.move(rows,2,0);ticks();network(ConnectivityManager.TYPE_WIFI);ticks();
            assertFalse(DownloadTraffic.waiting());rows=new ArrayList<>(m.getCurrentDownloads());queue.sort(rows);
            assertEquals(first,rows.get(0).request.id);
            assertEquals(0,rows.get(0).stopReason);assertEquals(0,rows.get(1).stopReason);
            assertEquals(DownloadQueue.WAIT,rows.get(2).stopReason);assertEquals(1,rows.get(3).stopReason);
        }finally{DownloadTraffic.monitor(app,false);Offline.queue=old;m.removeListener(queue);m.release();db.close();}
    }
    @Test public void downloadsRequireIdenticalEpisodesAndQuality(){
        Catalog.Item a=ep("a",1),b=ep("b",1),wrong=ep("c",2),remake=ep("d",1);remake.year="2000";
        List<List<Catalog.Item>> routes=Arrays.asList(Collections.singletonList(wrong),Collections.singletonList(remake),Collections.singletonList(a),Collections.singletonList(b));
        assertEquals(Collections.singletonList(b),DownloadPlan.alternatives(a,routes));
        assertFalse(DownloadPlan.faster("","",5000,10000));
        assertFalse(DownloadPlan.faster("1080p","720p",5000,10000));
        assertFalse(DownloadPlan.faster("1080p","1080p",5000,5500));
        assertTrue(DownloadPlan.faster("1080p","1080p",5000,8000));
        androidx.media3.common.Format video=new androidx.media3.common.Format.Builder().setSampleMimeType("video/avc").setWidth(1920).setHeight(1080).build();
        androidx.media3.common.Format low=video.buildUpon().setWidth(1280).setHeight(720).build();
        assertTrue(DownloadPlan.profile(new androidx.media3.exoplayer.source.TrackGroupArray(new androidx.media3.common.TrackGroup(video))).contains("1920×1080"));
        assertEquals("",DownloadPlan.profile(new androidx.media3.exoplayer.source.TrackGroupArray(new androidx.media3.common.TrackGroup(video,low))));
    }
    @Test public void indexSurvivesReopen()throws Exception{
        androidx.media3.database.StandaloneDatabaseProvider db=new androidx.media3.database.StandaloneDatabaseProvider(app);
        DownloaderFactory factory=r->{throw new AssertionError("no traffic in test");};
        DownloadManager m=new DownloadManager(app,new DefaultDownloadIndex(db,"Reopen"),factory);
        try{
            m.pauseDownloads();m.addDownload(Offline.request(ep("a",1)));m.addDownload(Offline.request(ep("a",2)),1);
            for(int k=0;k<150&&m.getCurrentDownloads().size()<2;k++){Shadows.shadowOf(Looper.getMainLooper()).idle();Thread.sleep(20);}
            assertEquals(2,m.getCurrentDownloads().size());
            m.release();m=new DownloadManager(app,new DefaultDownloadIndex(db,"Reopen"),factory);
            for(int k=0;k<150&&!m.isInitialized();k++){Shadows.shadowOf(Looper.getMainLooper()).idle();Thread.sleep(20);}
            assertEquals(2,m.getCurrentDownloads().size());
            assertTrue(DownloadQueue.active(m.getDownloadIndex().getDownload(ep("a",1).url)));
            assertFalse(DownloadQueue.active(m.getDownloadIndex().getDownload(ep("a",2).url)));
        }finally{m.release();db.close();}
    }
    @Test public void spaceAndBatchEstimate()throws Exception{
        assertTrue(DownloadPlan.fits(DownloadPlan.RESERVE+3000,1000,2000));
        assertFalse(DownloadPlan.fits(DownloadPlan.RESERVE+2999,1000,2000));
        try(ServerSocket server=new ServerSocket(0,3,InetAddress.getByName("127.0.0.1"))){
            String base="http://127.0.0.1:"+server.getLocalPort()+"/";
            Thread t=new Thread(()->{
                try{
                    for(int n=0;n<2;n++)try(Socket client=server.accept()){
                        BufferedReader in=new BufferedReader(new InputStreamReader(client.getInputStream()));
                        String line=in.readLine();while(!in.readLine().isEmpty()){}
                        boolean head=line.startsWith("HEAD /two.ts ");
                        byte[] body="#EXTM3U\n#EXTINF:8,\none.ts\n#EXTINF:8,\ntwo.ts\n#EXT-X-ENDLIST\n".getBytes();
                        OutputStream out=client.getOutputStream();
                        out.write(("HTTP/1.1 200 OK\r\nContent-Length: "+(head?150000:body.length)+"\r\nConnection: close\r\n\r\n").getBytes());
                        if(!head)out.write(body);out.flush();
                    }
                }catch(IOException ignored){}
            });t.setDaemon(true);t.start();
            Catalog.Item it=ep("a",1);it.url=base+"s.m3u8";
            Catalog.Item unknown=ep("a",2);unknown.url=base+"unresolved";
            DownloadPlan.Budget budget=DownloadPlan.batch(Arrays.asList(it,unknown));
            assertEquals(300000,budget.bytes);assertEquals(1,budget.unknown);
        }
    }
    @Test public void mediaSampleNotSearch()throws Exception{
        try(ServerSocket server=new ServerSocket(0,3,InetAddress.getByName("127.0.0.1"))){
            String url="http://127.0.0.1:"+server.getLocalPort()+"/";
            Thread t=new Thread(()->{
                try{
                    for(int n=0;n<2;n++)try(Socket client=server.accept()){
                        BufferedReader in=new BufferedReader(new InputStreamReader(client.getInputStream()));
                        String line=in.readLine();while(!in.readLine().isEmpty()){}
                        boolean playlist=line.contains("m3u8");
                        byte[] body=playlist?"#EXTM3U\n#EXTINF:8,\na.ts\n#EXT-X-ENDLIST\n".getBytes():new byte[65536];
                        if(!playlist)body[0]=0x47;
                        OutputStream out=client.getOutputStream();
                        out.write(("HTTP/1.1 200 OK\r\nContent-Type: "+(playlist?"application/vnd.apple.mpegurl":"video/mp2t")+"\r\nContent-Length: "+body.length+"\r\nConnection: close\r\n\r\n").getBytes());
                        out.write(body);out.flush();
                    }
                }catch(IOException ignored){}
            });t.setDaemon(true);t.start();
            Probe.Session probe=new Probe.Session();Catalog.Item it=ep("a",1);it.url=url+"a.m3u8";
            try{assertTrue(probe.measure(it)>0);}finally{probe.cancel();}
        }
    }
    @Test public void preloadBuilderAndBounds()throws Exception{
        assertFalse(PlayerActivity.nearEnd(1200000,1100000,0));
        assertTrue(PlayerActivity.nearEnd(1200000,1100000,65));
        assertFalse(PlayerActivity.nearEnd(1200000,1150000,65));
        android.content.Intent intent=new android.content.Intent(app,PlayerActivity.class);
        intent.putExtra("items",new JSONArray().put(ep("a",1).json()).put(ep("a",2).json()).toString());
        try(org.robolectric.android.controller.ActivityController<PlayerActivity> c=Robolectric.buildActivity(PlayerActivity.class,intent).create()){
            PlayerActivity a=c.get();
            Method ensure=PlayerActivity.class.getDeclaredMethod("ensurePlayer");ensure.setAccessible(true);
            Method release=PlayerActivity.class.getDeclaredMethod("releasePlayer");release.setAccessible(true);
            java.lang.reflect.Field field=PlayerActivity.class.getDeclaredField("preloader");field.setAccessible(true);
            try{assertNotNull(ensure.invoke(a));assertTrue(field.get(a) instanceof DefaultPreloadManager);}
            finally{release.invoke(a);}
            assertNull(field.get(a));
        }
    }
}
