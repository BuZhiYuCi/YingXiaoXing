package com.wangshaojie.libretv;

import androidx.media3.datasource.*;
import androidx.media3.exoplayer.offline.*;
import androidx.media3.common.StreamKey;
import android.net.Uri;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.util.*;
import java.net.*;
import java.io.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=android.app.Application.class)
public class TrackInterfaceTest {
    @Test public void dashAndBatchKeys()throws Exception{
        String manifest="<MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\" type=\"static\" mediaPresentationDuration=\"PT1M\" minBufferTime=\"PT1S\">"+
            "<Period start=\"PT0S\"><AdaptationSet mimeType=\"video/mp4\" codecs=\"avc1.4d401e\">"+
            "<Representation id=\"1\" bandwidth=\"100000\" width=\"640\" height=\"360\"><BaseURL>one.mp4</BaseURL></Representation>"+
            "<Representation id=\"2\" bandwidth=\"200000\" width=\"1280\" height=\"720\"><BaseURL>two.mp4</BaseURL></Representation></AdaptationSet>"+
            "<AdaptationSet mimeType=\"audio/mp4\" codecs=\"mp4a.40.2\" lang=\"zh\"><Representation id=\"3\" bandwidth=\"64000\"><BaseURL>zh.mp4</BaseURL></Representation></AdaptationSet>"+
            "<AdaptationSet mimeType=\"audio/mp4\" codecs=\"mp4a.40.2\" lang=\"en\"><Representation id=\"4\" bandwidth=\"64000\"><BaseURL>en.mp4</BaseURL></Representation></AdaptationSet></Period></MPD>";
        TrackPlan p=TrackPlan.dash(new androidx.media3.exoplayer.dash.manifest.DashManifestParser().parse(Uri.parse("https://example.org/video.mpd"),new ByteArrayInputStream(manifest.getBytes("UTF-8"))));
        assertEquals(2,p.video.size());assertEquals(2,p.tracks(p.video.get(0)).size());
        Catalog.Item it=new Catalog.Item();it.url="https://example.org/video.mpd";
        Catalog.Item copy=TrackPlan.with(it,p.video.get(1),p.audio.get(1));
        assertEquals(Arrays.asList(new StreamKey(0,0,1),new StreamKey(0,2,0)),Offline.request(copy).streamKeys);
        assertNull(TrackPlan.match(Collections.singletonList(p.video.get(0)),p.video.get(1)));
        assertSame(p.audio.get(1),TrackPlan.match(Arrays.asList(p.audio.get(1),p.audio.get(0)),p.audio.get(1)));
        assertEquals(0,TrackPlan.keys(it).size());assertEquals(1980000,DownloadPlan.dashSize(copy,p));
    }
    @Test public void selectedHlsOnly()throws Exception{
        android.app.Application app=RuntimeEnvironment.getApplication();
        DownloadManager m=Offline.manager(app);
        m.setRequirements(new androidx.media3.exoplayer.scheduler.Requirements(0));
        String master="#EXTM3U\n#EXT-X-VERSION:3\n"+
            "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"sound\",NAME=\"普通话\",LANGUAGE=\"zh\",DEFAULT=YES,AUTOSELECT=YES,URI=\"zh.m3u8\"\n"+
            "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"sound\",NAME=\"English\",LANGUAGE=\"en\",URI=\"en.m3u8\"\n"+
            "#EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360,AUDIO=\"sound\",CODECS=\"avc1.4d401e,mp4a.40.2\"\nlow.m3u8\n"+
            "#EXT-X-STREAM-INF:BANDWIDTH=1800000,RESOLUTION=1280x720,AUDIO=\"sound\",CODECS=\"avc1.4d401e,mp4a.40.2\"\nhigh.m3u8\n";
        Map<String,byte[]> files=new HashMap<>();
        files.put("index.m3u8",master.getBytes("UTF-8"));
        byte[] ts=java.nio.file.Files.readAllBytes(new File(System.getProperty("render.dir"),"../checkPlanet/test0.ts").toPath());
        for(String key:new String[]{"low","high","zh","en"}){
            files.put(key+".m3u8",("#EXTM3U\n#EXT-X-TARGETDURATION:8\n#EXTINF:8,\n"+key+".ts\n#EXT-X-ENDLIST\n").getBytes("UTF-8"));
            files.put(key+".ts",ts);
        }
        Set<String> seen=Collections.synchronizedSet(new HashSet<>());
        ServerSocket server=new ServerSocket(0,12,InetAddress.getByName("127.0.0.1"));
        String base="http://127.0.0.1:"+server.getLocalPort()+"/";
        Thread t=new Thread(()->{
            while(!server.isClosed())try(Socket socket=server.accept()){
                BufferedReader in=new BufferedReader(new InputStreamReader(socket.getInputStream()));
                String name=in.readLine().split(" ")[1].substring(1);while(!in.readLine().isEmpty()){}
                seen.add(name);byte[] data=files.get(name);
                OutputStream out=socket.getOutputStream();
                out.write(("HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Length: "+data.length+"\r\n\r\n").getBytes());out.write(data);out.flush();
            }catch(Exception ignored){}
        });t.setDaemon(true);t.start();
        try{
            Catalog.Item it=new Catalog.Item();it.title="Sample";it.url=base+"index.m3u8";
            TrackPlan plan=TrackPlan.inspect(it);assertEquals(2,plan.video.size());
            TrackPlan.Pick video=plan.video.get(1);assertTrue(video.label.startsWith("720p"));
            assertEquals(2,plan.tracks(video).size());
            Catalog.Item copy=TrackPlan.with(it,video,plan.tracks(video).get(1));
            DownloadRequest req=Offline.request(copy);
            assertEquals(Arrays.asList(new StreamKey(0,0,1),new StreamKey(0,1,1)),req.streamKeys);
            m.resumeDownloads();m.addDownload(req);
            Download result=null;
            for(int n=0;n<250;n++){
                Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(20);
                result=m.getDownloadIndex().getDownload(req.id);if(result!=null&&result.isTerminalState())break;
            }
            assertNotNull(result);assertEquals(Download.STATE_COMPLETED,result.state);
            assertEquals(req.streamKeys,TrackPlan.keys(Offline.item(result.request)));
            server.close();assertFalse(seen.contains("low.ts"));assertFalse(seen.contains("zh.ts"));
            for(String name:new String[]{"high.ts","en.ts"}){
                DataSource local=Offline.local(app).createDataSource();
                try{
                    local.open(new DataSpec(Uri.parse(base+name)));
                    ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[4096];
                    for(int n;(n=local.read(buf,0,buf.length))!=-1;)out.write(buf,0,n);
                    assertArrayEquals(ts,out.toByteArray());
                }finally{local.close();}
            }
        }finally{server.close();SpeedInterfaceTest.release(m);}
    }
}
