package com.wangshaojie.libretv;
import androidx.media3.exoplayer.offline.*;
import java.io.*;
import java.net.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=35,application=android.app.Application.class,qualifiers="zh-rCN-w390dp-h844dp-port-mdpi")
public class SpeedInterfaceTest {
    private static java.lang.reflect.Field field(String name)throws Exception{
        java.lang.reflect.Field f=Offline.class.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    static void release(DownloadManager m)throws Exception{
        assertSame(m,field("manager").get(null));
        androidx.media3.database.StandaloneDatabaseProvider db=
            (androidx.media3.database.StandaloneDatabaseProvider)field("database").get(null);
        java.util.concurrent.ExecutorService index=(java.util.concurrent.ExecutorService)field("index").get(null);
        index.submit(()->{}).get(5,TimeUnit.SECONDS);
        try{m.release();}
        finally{
            try{((androidx.media3.datasource.cache.SimpleCache)field("cache").get(null)).release();}
            finally{
                db.close();
                for(String name:new String[]{"cache","manager","queue","database"})field(name).set(null,null);
            }
        }
    }
    @Test public void closeAndReopenPausedIndex()throws Exception{
        android.app.Application app=RuntimeEnvironment.getApplication();
        DownloadManager m=Offline.manager(app);
        String id="paused-rc1";
        android.database.sqlite.SQLiteDatabase handle;
        try{
            handle=((androidx.media3.database.StandaloneDatabaseProvider)field("database").get(null)).getWritableDatabase();
            m.addDownload(new DownloadRequest.Builder(id,android.net.Uri.parse("https://example.invalid/test.mp4")).build(),1);
            for(int i=0;i<100&&m.getDownloadIndex().getDownload(id)==null;i++)Thread.sleep(20);
            assertNotNull(m.getDownloadIndex().getDownload(id));
        }finally{release(m);}
        assertFalse(handle.isOpen());
        DownloadManager reopened=Offline.manager(app);
        try{
            Download item=reopened.getDownloadIndex().getDownload(id);
            assertNotNull(item);assertEquals(Download.STATE_STOPPED,item.state);assertEquals(1,item.stopReason);
        }finally{release(reopened);}
    }
    @Test public void timedHls()throws Exception{run(false);run(false);run(false);}
    @Test public void speedScreen()throws Exception{run(true);}
    @Test public void etaNeedsSustainedTraffic(){
        DownloadRate m=new DownloadRate("estimate");
        m.record(10000,500000);assertEquals(0,m.stable(10100));
        m.record(10500,500000);assertEquals(0,m.stable(11000));
        m.record(11250,500000);assertEquals(1000000,m.stable(11500));
        assertEquals(0,m.stable(12800));
        m.record(16000,300000);assertEquals(0,m.stable(16000));
    }
    @Test public void meter(){
        DownloadRate meter=new DownloadRate("check");
        meter.record(10000,0);meter.record(10500,512);meter.record(10700,512);
        assertEquals(1024,meter.sample(11000));
        assertEquals("1.0 KB/s",DownloadRate.format(1024));
        assertEquals("1.50 MB/s",DownloadRate.format(1572864));
        assertEquals(0,meter.sample(14000));
    }
    private void run(boolean screen)throws Exception{
        android.app.Application app=RuntimeEnvironment.getApplication();
        android.net.ConnectivityManager cm=(android.net.ConnectivityManager)app.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
        Shadows.shadowOf(cm).setActiveNetworkInfo(org.robolectric.shadows.ShadowNetworkInfo.newInstance(
            android.net.NetworkInfo.DetailedState.CONNECTED,android.net.ConnectivityManager.TYPE_WIFI,0,true,true));
        DownloadManager m=Offline.manager(app);
        m.setRequirements(new androidx.media3.exoplayer.scheduler.Requirements(0));
        byte[] ts=java.nio.file.Files.readAllBytes(new File(System.getProperty("render.dir"),"../checkPlanet/test0.ts").toPath());
        StringBuilder txt=new StringBuilder("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:8\n");
        for(int k=0;k<72;k++)txt.append("#EXTINF:8.0,\n").append(k).append(".ts\n");
        byte[] playlist=txt.append("#EXT-X-ENDLIST\n").toString().getBytes("UTF-8");
        AtomicInteger active=new AtomicInteger(),peak=new AtomicInteger(),count=new AtomicInteger();
        ServerSocket server=new ServerSocket(0,20,InetAddress.getByName("127.0.0.1"));
        ExecutorService pool=Executors.newFixedThreadPool(20);
        Thread accept=new Thread(()->{
            while(!server.isClosed())try{
                Socket s=server.accept();
                pool.submit(()->{
                    try(Socket client=s){
                        int n=active.incrementAndGet();peak.accumulateAndGet(n,Math::max);
                        BufferedReader r=new BufferedReader(new InputStreamReader(client.getInputStream()));
                        byte[] bytes=r.readLine().contains("m3u8")?playlist:ts;
                        while(!r.readLine().isEmpty()){}
                        if(bytes==ts){count.incrementAndGet();Thread.sleep(screen?580:150);}
                        OutputStream out=client.getOutputStream();
                        out.write(("HTTP/1.1 200 OK\r\nContent-Length: "+bytes.length+"\r\nConnection: close\r\n\r\n").getBytes());
                        out.write(bytes);out.flush();
                    }catch(Exception e){throw new RuntimeException(e);}finally{active.decrementAndGet();}
                });
            }catch(IOException e){if(!server.isClosed())throw new RuntimeException(e);}
        });
        accept.setDaemon(true);accept.start();
        Catalog.Item item=new Catalog.Item();item.title="星际来客 · 第1集";item.url="http://127.0.0.1:"+server.getLocalPort()+"/video.m3u8";
        try{
            m.resumeDownloads();
            org.robolectric.android.controller.ActivityController<OfflineActivity> ctrl=screen?Robolectric.buildActivity(OfflineActivity.class).setup():null;
            long maxRate=0;long start=System.nanoTime();m.addDownload(Offline.request(item,(long)ts.length*72));
            Download job=null;
            for(int k=0;k<600;k++){
                Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(25);
                for(Download d:m.getCurrentDownloads()){
                    if(k%20==0)System.out.println("SAMPLE state="+d.state+" bytes="+d.getBytesDownloaded()+" rate="+DownloadRate.rate(d));
                    maxRate=Math.max(maxRate,DownloadRate.rate(d));
                }
                if(screen&&k==69){
                    Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(1200,TimeUnit.MILLISECONDS);
                    for(int t=0;t<6;t++){Thread.sleep(25);Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
                    OfflineActivity a=ctrl.get();
                    RenderTest.snap(a.getWindow().getDecorView(),"speed");
                    new InterfaceTest().find(a.getWindow().getDecorView(),"全部任务").performClick();
                    RenderTest.snap(a.getWindow().getDecorView(),"task192");
                    java.lang.reflect.Field field=OfflineActivity.class.getDeclaredField("summary");
                    field.setAccessible(true);
                    String label=((android.widget.TextView)field.get(a)).getText().toString();
                    assertTrue(label,label.contains("总速度")&&label.contains("B/s")&&!label.contains("总速度 0 B/s"));
                    InterfaceTest ui=new InterfaceTest();
                    ((android.view.View)ui.find(a.getWindow().getDecorView(),"设备可用").getParent().getParent()).performClick();
                    android.app.Dialog space=org.robolectric.shadows.ShadowDialog.getLatestDialog();
                    assertNotNull(ui.find(space.getWindow().getDecorView(),"队列还需下载"));
                    RenderTest.snap(space.getWindow().getDecorView(),"queue193");
                    space.dismiss();
                    ctrl.close();
                }
                job=m.getDownloadIndex().getDownload(item.url);
                if(job!=null&&job.isTerminalState())break;
            }
            long ms=(System.nanoTime()-start)/1000000;
            System.out.println("HLS_RESULT screen="+screen+" ms="+ms+" peak="+peak+" requests="+count+" bytes="+(ts.length*72)+" maxRate="+maxRate);
            assertTrue(maxRate>0);assertTrue(peak.get()>3);
            assertNotNull(job);assertEquals(Download.STATE_COMPLETED,job.state);assertEquals(72,count.get());assertEquals((long)ts.length*72,Offline.planned(job.request));
        }finally{server.close();pool.shutdownNow();release(m);}
    }
}
