package com.wangshaojie.libretv;
import androidx.media3.exoplayer.offline.*;
import androidx.media3.datasource.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import android.net.Uri;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=android.app.Application.class)
public class RangeInterfaceTest {
    @Test public void range()throws Exception{run(true);}
    @Test public void ignoredRange()throws Exception{run(false);}
    @Test public void changedVersion()throws Exception{run(true,true);}
    void run(boolean supports)throws Exception{run(supports,false);}
    void run(boolean supports,boolean change)throws Exception{
        android.app.Application app=RuntimeEnvironment.getApplication();
        android.net.ConnectivityManager cm=(android.net.ConnectivityManager)app.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
        Shadows.shadowOf(cm).setActiveNetworkInfo(org.robolectric.shadows.ShadowNetworkInfo.newInstance(
            android.net.NetworkInfo.DetailedState.CONNECTED,android.net.ConnectivityManager.TYPE_WIFI,0,true,true));
        DownloadManager m=Offline.manager(app);
        m.setRequirements(new androidx.media3.exoplayer.scheduler.Requirements(0));
        byte[] body=new byte[8*1024*1024];new Random(7).nextBytes(body);
        ServerSocket server=new ServerSocket(0,10,InetAddress.getByName("127.0.0.1"));
        ExecutorService pool=Executors.newFixedThreadPool(6);
        AtomicInteger active=new AtomicInteger(),peak=new AtomicInteger(),partsRead=new AtomicInteger();
        Thread accept=new Thread(()->{
            while(!server.isClosed())try{
                Socket client=server.accept();
                pool.submit(()->{
                    try(Socket s=client){
                        BufferedReader r=new BufferedReader(new InputStreamReader(s.getInputStream()));
                        String line;int from=0,to=body.length-1;boolean part=false;
                        while(!(line=r.readLine()).isEmpty())if(supports&&line.toLowerCase(Locale.ROOT).startsWith("range: bytes=")){
                            String[] parts=line.split("=")[1].split("-");
                            from=Integer.parseInt(parts[0]);if(parts.length>1)to=Integer.parseInt(parts[1]);part=true;
                        }
                        OutputStream out=s.getOutputStream();
                        if(part&&to>0)partsRead.incrementAndGet();
                        String version=change&&part&&to>0?"v2":"v1";
                        String status=part?"206 Partial Content\r\nContent-Range: bytes "+from+"-"+to+"/"+body.length:"200 OK";
                        out.write(("HTTP/1.1 "+status+"\r\nETag: \""+version+"\"\r\nContent-Length: "+(to-from+1)+"\r\nConnection: close\r\n\r\n").getBytes());
                        int n=active.incrementAndGet();
                        try{
                            if(to-from>1)peak.accumulateAndGet(n,Math::max);
                            for(int k=from;k<=to;k+=131072){
                                if(supports)Thread.sleep(30);
                                out.write(body,k,Math.min(to-k+1,131072));
                            }
                        }finally{active.decrementAndGet();}
                    }catch(Exception ignored){}
                });
            }catch(IOException ignored){}
        });
        accept.setDaemon(true);accept.start();
        Catalog.Item item=new Catalog.Item();item.title="测试数据";item.url="http://127.0.0.1:"+server.getLocalPort()+"/sample.mp4";
        try{
            m.resumeDownloads();long start=System.nanoTime();m.addDownload(Offline.request(item));
            Download job=null;
            for(int k=0;k<450;k++){
                Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(25);
                job=m.getDownloadIndex().getDownload(item.url);
                if(job!=null&&job.isTerminalState())break;
            }
            System.out.println("MP4_RESULT range="+supports+" ms="+(System.nanoTime()-start)/1000000+" peak="+peak+" parts="+partsRead+" change="+change);
            assertNotNull(job);assertEquals(Download.STATE_COMPLETED,job.state);
            if(supports&&!change){assertTrue(peak.get()>1);assertEquals(4,partsRead.get());}
            server.close();
            DataSource source=Offline.local(app).createDataSource();
            try{
                assertEquals(body.length,source.open(new DataSpec(Uri.parse(item.url))));
                byte[] actual=new byte[body.length];int pos=0;
                while(pos<actual.length){int n=source.read(actual,pos,actual.length-pos);if(n<0)break;pos+=n;}
                assertEquals(body.length,pos);assertArrayEquals(body,actual);
            }finally{source.close();}
        }finally{server.close();pool.shutdownNow();SpeedInterfaceTest.release(m);}
    }
}
