package com.wangshaojie.libretv;
import static org.junit.Assert.*;
import java.util.*;
import java.io.*;
import java.net.*;
import android.app.*;
import android.view.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowDialog;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=35,application=android.app.Application.class,qualifiers="zh-rCN-w390dp-h844dp-port-mdpi")
public class PreflightTest {
    ServerSocket server;
    private Catalog.Item episode(){
        Catalog.Item ep=new Catalog.Item();ep.title="云端 · 第1集";ep.url=base+"original.mp4";ep.line="主线";
        ep.source=base+"cms";ep.vodId="18";ep.year="2026";ep.sourceName="测试片源";return ep;
    }
    private org.robolectric.android.controller.ActivityController<PlayerActivity> player(Catalog.Item ep){
        android.content.Intent intent=new android.content.Intent(RuntimeEnvironment.getApplication(),PlayerActivity.class)
            .putExtra("items",new org.json.JSONArray().put(ep.json()).toString());
        return Robolectric.buildActivity(PlayerActivity.class,intent).create();
    }
    private java.lang.reflect.Field member(String name)throws Exception{
        java.lang.reflect.Field f=PlayerActivity.class.getDeclaredField(name);f.setAccessible(true);return f;
    }
    private java.lang.reflect.Method method(String name,Class<?>... args)throws Exception{
        java.lang.reflect.Method m=PlayerActivity.class.getDeclaredMethod(name,args);m.setAccessible(true);return m;
    }
    private View option(View v,String name){
        if(name.contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))return v;
        if(v instanceof ViewGroup)for(int k=0;k<((ViewGroup)v).getChildCount();k++){
            View result=option(((ViewGroup)v).getChildAt(k),name);if(result!=null)return result;
        }
        return null;
    }
    @Test public void directionalHoldAndPin()throws Exception{
        Catalog.Item ep=episode();Store store=new Store(RuntimeEnvironment.getApplication());
        store.putObject("preferences",new org.json.JSONObject().put("holdRate",4));
        try(org.robolectric.android.controller.ActivityController<PlayerActivity> ctrl=player(ep)){
            PlayerActivity p=ctrl.get();
            method("holdOptions").invoke(p);
            Dialog dialog=ShadowDialog.getLatestDialog();View root=dialog.getWindow().getDecorView();
            assertTrue(option(root,"回退 4 倍").isSelected());assertTrue(option(root,"快进 4 倍").isSelected());
            option(root,"回退 2 倍").performClick();option(root,"快进 5 倍").performClick();
            RenderTest.snap(root,"hold195");
            new InterfaceTest().find(root,"应用").performClick();
            method("setLineLocked",boolean.class).invoke(p,true);
            assertEquals("主线",RoutePin.line(store,ep));
            Catalog.Item other=episode();other.vodId="19";
            assertEquals("",RoutePin.line(store,other));
            assertSame(ep,RoutePin.preferred(store,Arrays.asList(other,ep),other));
        }
        ep.title="云端 · 第2集";ep.url=base+"two.mp4";
        try(org.robolectric.android.controller.ActivityController<PlayerActivity> ctrl=player(ep)){
            PlayerActivity p=ctrl.get();
            assertEquals(2,method("holdRate",boolean.class).invoke(p,true));
            assertEquals(5,method("holdRate",boolean.class).invoke(p,false));
            assertTrue(member("lineLocked").getBoolean(p));
            method("setLineLocked",boolean.class).invoke(p,false);assertEquals("",RoutePin.line(store,ep));
        }
    }
    @Test public void missingPinnedRouteNeedsUnlock()throws Exception{
        Catalog.Item ep=episode();Store store=new Store(RuntimeEnvironment.getApplication());
        RoutePin.save(store,ep,true);
        android.content.Intent intent=new android.content.Intent(RuntimeEnvironment.getApplication(),DetailActivity.class)
            .putExtra("item",ep.json().toString());
        try(org.robolectric.android.controller.ActivityController<DetailActivity> ctrl=Robolectric.buildActivity(DetailActivity.class,intent).setup()){
            DetailActivity page=ctrl.get();InterfaceTest ui=new InterfaceTest();View root=page.getWindow().getDecorView();
            for(int n=0;n<100&&ui.find(root,"解除锁定并重新选线")==null;n++){Thread.sleep(20);InterfaceTest.idle();}
            assertNotNull(ui.find(root,"锁定线路已不可用"));
            assertEquals("主线",RoutePin.line(store,ep));assertNull(Shadows.shadowOf(page).getNextStartedActivity());
            ui.find(root,"解除锁定并重新选线").performClick();
            assertEquals("",RoutePin.line(store,ep));
            for(int n=0;n<100&&ui.find(root,"高清 · 直连")==null;n++){Thread.sleep(20);InterfaceTest.idle();}
            assertNotNull(ui.find(root,"高清 · 直连"));
        }
    }
    @Test public void lockedDetail()throws Exception{
        Catalog.Item ep=episode();ep.line="高清";Store store=new Store(RuntimeEnvironment.getApplication());
        RoutePin.save(store,ep,true);
        android.content.Intent intent=new android.content.Intent(RuntimeEnvironment.getApplication(),DetailActivity.class)
            .putExtra("item",ep.json().toString());
        try(org.robolectric.android.controller.ActivityController<DetailActivity> ctrl=Robolectric.buildActivity(DetailActivity.class,intent).setup()){
            DetailActivity page=ctrl.get();
            java.lang.reflect.Field selected=DetailActivity.class.getDeclaredField("selected");selected.setAccessible(true);
            for(int n=0;n<100&&((List<?>)selected.get(page)).isEmpty();n++){Thread.sleep(20);InterfaceTest.idle();}
            assertEquals("高清",((Catalog.Item)((List<?>)selected.get(page)).get(0)).line);
            new InterfaceTest().find(page.getWindow().getDecorView(),"错误页 · 直连").performClick();
            Dialog d=ShadowDialog.getLatestDialog();assertTrue(d.isShowing());
            new InterfaceTest().find(d.getWindow().getDecorView(),"取消").performClick();
            assertEquals("高清",RoutePin.line(store,ep));
        }
    }
    @Test public void stalledCandidateIsSampled()throws Exception{
        try(org.robolectric.android.controller.ActivityController<PlayerActivity> ctrl=player(episode())){
            PlayerActivity p=ctrl.get();
            Object stub=java.lang.reflect.Proxy.newProxyInstance(p.getClassLoader(),new Class[]{androidx.media3.exoplayer.ExoPlayer.class},(o,m,args)->{
                if(m.getName().equals("getPlaybackState"))return 2;
                if(m.getName().equals("getPlayWhenReady"))return true;
                if(m.getReturnType()==long.class)return 2000L;
                if(m.getReturnType()==int.class)return 0;
                if(m.getReturnType()==boolean.class)return false;
                return null;
            });
            member("player").set(p,stub);
            try{
                RouteStats.Stall stall=(RouteStats.Stall)member("stall").get(p);
                ((org.json.JSONObject)member("prefs").get(p)).put("smartRoute",false).put("autoStall",false);
                stall.since=0;
                org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(6));
                stall.since=android.os.SystemClock.elapsedRealtime()-5001;
                assertTrue(stall.since>=0);
                method("inspectStall",int.class,boolean.class,boolean.class).invoke(p,2,true,false);
                for(int n=0;n<120&&member("stallDialog").get(p)==null;n++){Thread.sleep(20);InterfaceTest.idle();}
                Dialog d=(Dialog)member("stallDialog").get(p);assertNotNull(seen+" since="+stall.since+" session="+member("stallCheck").get(p)+" finished="+p.isFinishing()+" message="+((android.widget.TextView)member("osd").get(p)).getText(),d);
                assertTrue(seen.contains("error.mp4"));assertTrue(seen.contains("valid.ts"));
                assertTrue(d.isShowing());RenderTest.snap(d.getWindow().getDecorView(),"stall195");
                method("inspectStall",int.class,boolean.class,boolean.class).invoke(p,3,true,true);
                assertFalse(d.isShowing());assertNull(member("stallCheck").get(p));
                method("setLineLocked",boolean.class).invoke(p,true);
                assertEquals(false,method("trySwitch",boolean.class).invoke(p,true));
            }finally{member("player").set(p,null);}
        }
    }
    String base;
    Set<String> seen=Collections.synchronizedSet(new HashSet<>());
    @Before public void start()throws Exception{
        DownloadTraffic.monitor(RuntimeEnvironment.getApplication(),false);
        server=new ServerSocket(0,12,InetAddress.getByName("127.0.0.1"));
        base="http://127.0.0.1:"+server.getLocalPort()+"/";
        Thread thread=new Thread(()->{
            while(!server.isClosed())try(Socket s=server.accept()){
                BufferedReader in=new BufferedReader(new InputStreamReader(s.getInputStream()));
                String request=in.readLine();if(request==null)continue;
                boolean head=request.startsWith("HEAD");String name=request.split(" ")[1].substring(1);
                String line;boolean range=false;
                while((line=in.readLine())!=null&&!line.isEmpty())if(line.equalsIgnoreCase("Range: bytes=0-0"))range=true;
                seen.add(name);
                String code="200 OK",extra="",type="application/vnd.apple.mpegurl";
                byte[] body=new byte[0];long size=-1;
                if(name.startsWith("cms?")){
                    type="application/json";
                    org.json.JSONObject v=new org.json.JSONObject().put("vod_name","云端").put("vod_id","18").put("vod_year","2026")
                        .put("vod_play_from","错误页$$$高清").put("vod_play_url","第1集$"+base+"error.mp4$$$第1集$"+base+"valid.m3u8");
                    body=new org.json.JSONObject().put("list",new org.json.JSONArray().put(v)).toString().getBytes("UTF-8");
                }else if(name.equals("error.mp4")){
                    type="text/html";body="<html>not media</html>".getBytes();
                }else if(name.endsWith(".mp4")){
                    type="video/mp4";
                    if(name.startsWith("first"))size=100000;
                    else if(head)code="405 Method Not Allowed";
                    else if(range){code="206 Partial Content";extra="Content-Range: bytes 0-0/350000\r\n";body=new byte[]{0};}
                }else if(name.endsWith(".ts")){
                    if(name.startsWith("slow")&&!head)Thread.sleep(190);
                    type="video/mp2t";body=new byte[49152];body[0]=71;
                }else if(name.endsWith("index.m3u8")){
                    String low="#EXT-X-STREAM-INF:BANDWIDTH=200000,RESOLUTION=640x360\nlow.m3u8\n";
                    String high="#EXT-X-STREAM-INF:BANDWIDTH=900000,RESOLUTION=1280x720\n"+name.split("-")[0]+".m3u8\n";
                    body=("#EXTM3U\n"+(name.startsWith("slow")?low+high:name.startsWith("wrong")?low:high+low)).getBytes("UTF-8");
                }else body=("#EXTM3U\n#EXT-X-TARGETDURATION:8\n#EXTINF:8,\n"+name.replace(".m3u8",".ts")+"\n#EXT-X-ENDLIST\n").getBytes("UTF-8");
                OutputStream out=s.getOutputStream();
                out.write(("HTTP/1.1 "+code+"\r\nContent-Type: "+type+"\r\nConnection: close\r\n"+extra+"Content-Length: "+(size<0?body.length:size)+"\r\n\r\n").getBytes("UTF-8"));
                if(!head)out.write(body);out.flush();
            }catch(Exception ignored){}
        });thread.setDaemon(true);thread.start();
    }
    @After public void close()throws Exception{server.close();}
    Catalog.Item item(String name){
        Catalog.Item i=new Catalog.Item();i.url=base+name;i.title="归途 · 第2集";i.year="2026";i.source=base+name+"/";i.vodId="14";
        return i;
    }
    @Test public void unequalEpisodesRangeAndOverflow(){
        DownloadPlan.Budget b=DownloadPlan.batch(Arrays.asList(item("first.mp4"),item("second.mp4"),item("unsupported.abc")));
        assertEquals(450000,b.bytes);
        List<androidx.media3.exoplayer.offline.DownloadRequest> requests=Offline.plan(
            Arrays.asList(item("second.mp4"),item("first.mp4")),Collections.emptyList(),b.sizes);
        assertEquals(350000,Offline.planned(requests.get(0)));
        assertEquals(100000,Offline.planned(requests.get(1)));
        assertEquals(-1,Offline.planned(Offline.request(item("first.mp4"))));
        androidx.media3.exoplayer.offline.Download queued=new androidx.media3.exoplayer.offline.Download(
            requests.get(0),androidx.media3.exoplayer.offline.Download.STATE_QUEUED,1,1,-1,0,0);
        assertEquals(350000,OfflineActivity.total(queued,0));
        assertEquals(350000,DownloadPlan.queued(Collections.singletonList(queued)).bytes);
        assertEquals(-1,OfflineActivity.total(queued,360000));
        assertEquals(1,b.unknown);
        assertEquals(Long.MAX_VALUE,DownloadPlan.add(Long.MAX_VALUE-2,10));
        assertFalse(DownloadPlan.fits(Long.MAX_VALUE,Long.MAX_VALUE-2,10));
    }
    @Test public void correctVariantRemappedAcrossSources()throws Exception{
        Catalog.Item a=item("slow-index.m3u8"),fast=item("fast-index.m3u8"),wrong=item("wrong-index.m3u8");
        TrackPlan p=TrackPlan.inspect(a);a=TrackPlan.with(a,p.video.get(1),null);
        assertEquals(49152,DownloadPlan.estimate(a));
        Probe.Session probe=new Probe.Session();
        try{
            DownloadCompare.Result r=DownloadCompare.select(null,a,Arrays.asList(wrong,fast),probe);
            assertEquals(1,r.samples);assertTrue(r.top>r.base);assertEquals(fast.url,r.choice.url);
            assertEquals(0,TrackPlan.keys(r.choice).get(0).streamIndex);
            assertTrue(seen.contains("slow.ts")&&seen.contains("fast.ts"));assertFalse(seen.contains("low.m3u8"));
            probe.cancel();assertSame(a,DownloadCompare.select(null,a,Collections.singletonList(fast),probe).choice);
        }finally{probe.cancel();}
    }
    @Test public void batchPreviewAndCancel()throws Exception{
        try(org.robolectric.android.controller.ActivityController<Activity> ctrl=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=ctrl.get();Ui.palette(a,new org.json.JSONObject());InterfaceTest ui=new InterfaceTest();
            List<Catalog.Item> original=new ArrayList<>(),alternative=new ArrayList<>();
            for(int i=1;i<=2;i++){
                Catalog.Item from=item("slow"+i+"-index.m3u8"),to=item("fast"+i+"-index.m3u8");
                from.title=to.title="归途 · 第"+i+"集";to.line="线路二";
                TrackPlan p=TrackPlan.inspect(from);
                original.add(TrackPlan.with(from,p.video.get(1),null));alternative.add(to);
            }
            DownloadCompare.compare(a,original,Collections.singletonList(alternative),Collections.emptyList());
            Dialog first=ShadowDialog.getLatestDialog();
            for(int i=0;i<200&&first.isShowing();i++){Thread.sleep(15);InterfaceTest.idle();}
            Dialog d=ShadowDialog.getLatestDialog();assertNotSame(first,d);
            assertTrue(seen.contains("fast1.ts")&&seen.contains("fast2.ts"));
            RenderTest.sheet(d,"compare190");
            View root=d.getWindow().getDecorView();assertNotNull(ui.find(root,"采用优选"));assertNotNull(ui.find(root,"用原线路"));
            ui.find(root,"取消").performClick();InterfaceTest.idle();assertFalse(d.isShowing());
            assertTrue(original.get(0).url.contains("slow1"));
        }
    }
    @Test public void capacityDialogs()throws Exception{
        try(org.robolectric.android.controller.ActivityController<Activity> ctrl=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=ctrl.get();Ui.palette(a,new org.json.JSONObject());InterfaceTest ui=new InterfaceTest();
            DownloadPlan.Budget budget=new DownloadPlan.Budget();budget.include(50000000);budget.include(-1);
            List<Catalog.Item> batch=Arrays.asList(item("first.mp4"),item("second.mp4"));
            Offline.review(a,batch,Collections.emptyList(),budget);
            Dialog d=ShadowDialog.getLatestDialog();assertNotNull(d);RenderTest.sheet(d,"uncertain190");
            assertNotNull(ui.find(d.getWindow().getDecorView(),"仍然排队"));d.dismiss();
            budget.include(Long.MAX_VALUE);
            Offline.review(a,batch,Collections.emptyList(),budget);d=ShadowDialog.getLatestDialog();
            assertNotNull(ui.find(d.getWindow().getDecorView(),"预计空间不足"));
            assertNull(ui.find(d.getWindow().getDecorView(),"仍然排队"));d.dismiss();
        }
    }
}
