package com.wangshaojie.libretv;
import androidx.media3.exoplayer.offline.*;
import androidx.media3.datasource.*;
import java.io.*;
import java.net.*;
import java.util.*;
import android.net.Uri;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=35,application=android.app.Application.class,qualifiers="zh-rCN-w390dp-h844dp-port-mdpi")
public class DownloadInterfaceTest {
    private Catalog.Item ep(String label,String line){
        Catalog.Item item=new Catalog.Item();item.title="星河 · "+label;item.line=line;
        item.url="https://example.org/"+label+line+".mp4";return item;
    }
    @Test public void offlineSequence(){
        Catalog.Item first=ep("第1集","甲"),bonus=ep("幕后花絮","甲"),third=ep("EP03","甲"),other=ep("01","乙");
        List<Catalog.Item> list=Arrays.asList(bonus,third,first,other);
        assertEquals(0,OfflineEpisodes.sort(list,2));
        assertSame(bonus,list.get(3));assertEquals(OfflineEpisodes.GAP,OfflineEpisodes.next(list,0));
        assertEquals(OfflineEpisodes.END,OfflineEpisodes.next(list,2));
        Catalog.Item second=ep("第02集","甲");
        list=Arrays.asList(third,other,bonus,second,first);
        int from=OfflineEpisodes.sort(list,4);
        assertSame(first,list.get(from));assertSame(second,list.get(OfflineEpisodes.next(list,from)));
        assertSame(third,list.get(OfflineEpisodes.next(list,2)));
    }
    @Test public void seasonsAndDuplicates(){
        Catalog.Item first=ep("S01E01","主"),alt=ep("S01E02","备"),same=ep("第1季第2集","主"),nextSeason=ep("S02E03","主");
        List<Catalog.Item> list=Arrays.asList(first,alt,same,nextSeason);
        assertEquals(2,OfflineEpisodes.next(list,0));assertEquals(OfflineEpisodes.END,OfflineEpisodes.next(list,2));
        first.line="其他";assertEquals(OfflineEpisodes.AMBIGUOUS,OfflineEpisodes.next(list,0));
        first.trackLabel=alt.trackLabel="720p";assertEquals(1,OfflineEpisodes.next(list,0));
        alt.vodId="another";same.title="另一部 · 第1季第2集";assertEquals(OfflineEpisodes.END,OfflineEpisodes.next(list,0));
    }
    @Test public void skippedOutroStopsAtGap()throws Exception{
        android.content.Intent intent;
        try(org.robolectric.android.controller.ActivityController<android.app.Activity> origin=Robolectric.buildActivity(android.app.Activity.class).setup()){
        android.app.Activity app=origin.get();
        Playback.open(app,Arrays.asList(ep("第3集","A"),ep("第1集","A")),1,Collections.emptyList(),true);
        intent=Shadows.shadowOf(app).getNextStartedActivity();
        }
        assertEquals(0,intent.getIntExtra("index",-1));
        try(org.robolectric.android.controller.ActivityController<PlayerActivity> ctrl=Robolectric.buildActivity(PlayerActivity.class,intent).create()){
            PlayerActivity activity=ctrl.get();
            java.lang.reflect.Field player=PlayerActivity.class.getDeclaredField("player");
            player.setAccessible(true);
            boolean[] paused={false};
            Object stub=java.lang.reflect.Proxy.newProxyInstance(activity.getClassLoader(),
                new Class[]{androidx.media3.exoplayer.ExoPlayer.class},(obj,m,args)->{
                    if(m.getName().equals("getDuration"))return 120000L;
                    if(m.getName().equals("getCurrentPosition"))return 115000L;
                    if(m.getName().equals("isPlaying"))return true;
                    if(m.getName().equals("pause"))paused[0]=true;
                    if(m.getName().equals("prepare")||m.getName().equals("setMediaSource"))fail("Unexpected playback");
                    if(m.getReturnType()==boolean.class)return false;
                    if(m.getReturnType()==long.class)return 0L;
                    if(m.getReturnType()==int.class)return 0;
                    return null;
                });
            java.lang.reflect.Field outro=PlayerActivity.class.getDeclaredField("outro");
            outro.setAccessible(true);outro.setInt(activity,10);
            java.lang.reflect.Method skip=PlayerActivity.class.getDeclaredMethod("skipIfNeeded");skip.setAccessible(true);
            player.set(activity,stub);
            try{skip.invoke(activity);}finally{player.set(activity,null);}
            assertTrue(paused[0]);
            assertNotNull(new InterfaceTest().find(activity.getWindow().getDecorView(),"下一集未缓存，已停止连播"));
        }
    }
    @Test public void spaceBudget(){
        long reserve=DownloadPlan.RESERVE;
        assertEquals(0,OfflineSpace.margin(reserve+100,100));
        assertEquals(-1,OfflineSpace.margin(reserve+99,100));
        assertEquals(-Long.MAX_VALUE,OfflineSpace.margin(0,Long.MAX_VALUE));
        assertEquals("部分任务大小未知",OfflineSpace.verdict(100,1));
        assertEquals("空间至少还差",OfflineSpace.verdict(-1,1));
        assertEquals("预计还差",OfflineSpace.verdict(-1,0));
        assertEquals("扣除队列和预留后约剩",OfflineSpace.verdict(100,0));
    }
    static class ListViewForTest {
        static void openSecond(OfflineActivity a)throws Exception{
            java.lang.reflect.Field f=OfflineActivity.class.getDeclaredField("list");f.setAccessible(true);
            android.widget.ListView list=(android.widget.ListView)f.get(a);
            assertEquals(1,list.getCount());list.performItemClick(list.getChildAt(0),0,0);
            RenderTest.snap(a.getWindow().getDecorView(),"episodes140");
            assertEquals(3,list.getCount());
            list.performItemClick(list.getChildAt(1),1,1);
        }
    }
    private static void multi(OfflineActivity a,DownloadManager manager,List<Download> done)throws Exception{
        java.lang.reflect.Field field=OfflineActivity.class.getDeclaredField("list");
        field.setAccessible(true);
        android.widget.ListView list=(android.widget.ListView)field.get(a);
        android.view.View root=a.getWindow().getDecorView();
        InterfaceTest ui=new InterfaceTest();
        assertTrue(list.getOnItemLongClickListener().onItemLongClick(list,list.getChildAt(0),0,0));
        assertNotNull(ui.find(root,"已选 1 项"));
        list.performItemClick(list.getChildAt(1),1,1);
        assertNotNull(ui.find(root,"已选 2 项"));
        assertNull(Shadows.shadowOf(a).getNextStartedActivity());
        ui.find(root,"全选").performClick();
        assertNotNull(ui.find(root,"已选 3 项"));
        ui.find(root,"取消全选").performClick();
        assertFalse(ui.find(root,"删除").isEnabled());
        ui.find(root,"全选").performClick();
        list.performItemClick(list.getChildAt(2),2,2);
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(5200,java.util.concurrent.TimeUnit.MILLISECONDS);
        for(int n=0;n<5;n++)idle();
        assertNotNull(ui.find(root,"已选 2 项"));
        RenderTest.snap(root,"selection");
        ui.find(root,"删除").performClick();
        android.app.Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        RenderTest.sheet(dialog,"delete");
        ui.find(dialog.getWindow().getDecorView(),"取消").performClick();
        assertNotNull(ui.find(root,"已选 2 项"));
        a.onBackPressed();assertFalse(a.isFinishing());
        ui.find(root,"选择").performClick();
        ui.find(root,"全选").performClick();
        list.performItemClick(list.getChildAt(2),2,2);
        ui.find(root,"删除").performClick();
        dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        ui.find(dialog.getWindow().getDecorView(),"删除").performClick();
        Set<String> sent=new HashSet<>();
        android.content.Intent action;
        while((action=Shadows.shadowOf(a).getNextStartedService())!=null){
            if(!DownloadService.ACTION_REMOVE_DOWNLOAD.equals(action.getAction()))continue;
            String id=action.getStringExtra(DownloadService.KEY_CONTENT_ID);
            assertTrue(sent.add(id));manager.removeDownload(id);
        }
        assertEquals(new HashSet<>(Arrays.asList(done.get(0).request.id,done.get(1).request.id)),sent);
        for(int k=0;k<80&&manager.getDownloadIndex().getDownload(done.get(1).request.id)!=null;k++)idle();
        assertNull(manager.getDownloadIndex().getDownload(done.get(1).request.id));
        assertNotNull(manager.getDownloadIndex().getDownload(done.get(2).request.id));
    }
    private static void idle()throws Exception{
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(25);
    }
    private byte[] read(String url)throws Exception{
        DataSource source=Offline.local(RuntimeEnvironment.getApplication()).createDataSource();
        try{
            source.open(new DataSpec(Uri.parse(url)));
            ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[2048];
            for(int n;(n=source.read(buf,0,buf.length))!=-1;)out.write(buf,0,n);
            return out.toByteArray();
        }finally{source.close();}
    }
    @Test public void reorderWithMediaManager()throws Exception{
        android.app.Application app=RuntimeEnvironment.getApplication();
        androidx.media3.database.StandaloneDatabaseProvider db=new androidx.media3.database.StandaloneDatabaseProvider(app);
        DownloadManager m=new DownloadManager(app,new DefaultDownloadIndex(db,"QueueTest"),r->{throw new AssertionError("queue should stay paused");});
        DownloadQueue queue=new DownloadQueue(app,m);m.addListener(queue);
        try{
        m.setRequirements(new androidx.media3.exoplayer.scheduler.Requirements(0));m.pauseDownloads();
        for(int n=0;n<4;n++){
            Catalog.Item item=new Catalog.Item();item.url="https://example.org/"+n+".mp4";
            m.addDownload(Offline.request(item),n==3?1:0);
        }
        for(int n=0;n<100&&m.getCurrentDownloads().size()<4;n++)idle();
        List<Download> rows=new ArrayList<>(m.getCurrentDownloads());
        assertEquals(4,rows.size());queue.sort(rows);
        Download last=rows.get(2),pushed=rows.get(1),paused=rows.get(3);
        queue.move(rows,2,0);
        for(int k=0;k<10;k++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(150,java.util.concurrent.TimeUnit.MILLISECONDS);idle();}
        rows=new ArrayList<>(m.getCurrentDownloads());queue.sort(rows);
        assertEquals(last.request.id,rows.get(0).request.id);
        assertEquals(0,m.getDownloadIndex().getDownload(last.request.id).stopReason);
        assertEquals(DownloadQueue.WAIT,m.getDownloadIndex().getDownload(pushed.request.id).stopReason);
        assertEquals(1,m.getDownloadIndex().getDownload(paused.request.id).stopReason);
        m.setStopReason(last.request.id,1);
        for(int k=0;k<10;k++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(150,java.util.concurrent.TimeUnit.MILLISECONDS);idle();}
        assertEquals(0,m.getDownloadIndex().getDownload(pushed.request.id).stopReason);
        assertEquals(1,m.getDownloadIndex().getDownload(paused.request.id).stopReason);
        assertEquals(-1,OfflineActivity.estimate(-1,100,0));
        assertEquals(400,OfflineActivity.estimate(-1,100,25));
        assertEquals(360,OfflineActivity.estimate(360,100,25));
        }finally{m.removeListener(queue);m.release();db.close();}
    }
    @Test public void offlineQueue()throws Exception{
        android.app.Application app=RuntimeEnvironment.getApplication();
        DownloadManager m=Offline.manager(app);
        try{
        m.setRequirements(new androidx.media3.exoplayer.scheduler.Requirements(0));
        Map<String,byte[]> fixtures=new LinkedHashMap<>();
        for(String name:new String[]{"test.mp4","test.m3u8","test0.ts"})
            fixtures.put(name,java.nio.file.Files.readAllBytes(new File(System.getProperty("render.dir"),"../checkPlanet/"+name).toPath()));
        fixtures.put("second.mp4",fixtures.get("test.mp4"));
        ServerSocket server=new ServerSocket(0,10,InetAddress.getByName("127.0.0.1"));
        String base="http://127.0.0.1:"+server.getLocalPort()+"/";
        java.util.concurrent.atomic.AtomicInteger attempts=new java.util.concurrent.atomic.AtomicInteger();
        Thread worker=new Thread(()->{
            while(!server.isClosed())try(Socket s=server.accept()){
                BufferedReader r=new BufferedReader(new InputStreamReader(s.getInputStream()));
                String name=r.readLine().split(" ")[1].substring(1);
                while(!r.readLine().isEmpty()){}
                byte[] bytes=fixtures.get(name);
                OutputStream out=s.getOutputStream();
                if(name.equals("test0.ts")&&attempts.getAndIncrement()==0){
                    out.write("HTTP/1.1 503 Service Unavailable\r\nConnection: close\r\nContent-Length: 0\r\n\r\n".getBytes("UTF-8"));
                    out.flush();continue;
                }
                out.write(("HTTP/1.1 200 OK\r\nContent-Length: "+bytes.length+"\r\nConnection: close\r\n\r\n").getBytes());
                out.write(bytes);out.flush();
            }catch(Exception e){if(!server.isClosed())throw new RuntimeException(e);}
        });
        worker.setDaemon(true);worker.start();
        List<Catalog.Item> items=new ArrayList<>();
        for(String name:new String[]{"test.mp4","test.m3u8","second.mp4"}){
            Catalog.Item i=new Catalog.Item();i.title="长夜尽头 · 第"+(items.size()+1)+"集";i.url=base+name;
            i.source="sample";i.vodId="101";items.add(i);
        }
        Catalog.Item skip=new Catalog.Item();skip.live=true;skip.url=items.get(1).url;assertNull(Offline.request(skip));
        List<Download> done=new ArrayList<>();
        try{
            m.resumeDownloads();
            for(List<Catalog.Item> selected:Arrays.asList(items.subList(0,1),Arrays.asList(items.get(0),items.get(1),items.get(2),items.get(2)))){
                List<DownloadRequest> pending=Offline.plan(selected,done);
                assertEquals(done.isEmpty()?1:2,pending.size());
                for(DownloadRequest req:pending)m.addDownload(req);
                for(DownloadRequest req:pending){
                    Download job=null;
                    for(int n=0;n<240;n++){
                        idle();job=m.getDownloadIndex().getDownload(req.id);
                        if(job!=null&&job.isTerminalState())break;
                    }
                    assertNotNull(job);assertEquals(req.id,Download.STATE_COMPLETED,job.state);done.add(job);
                }
            }
        }finally{server.close();worker.join(1000);}
        assertTrue(Offline.plan(items,done).isEmpty());
        Catalog.Item direct=Catalog.Item.from(items.get(0).json());direct.source="";
        android.content.Intent detail=new android.content.Intent(app,DetailActivity.class).putExtra("item",direct.json().toString());
        try(org.robolectric.android.controller.ActivityController<DetailActivity> ctrl=Robolectric.buildActivity(DetailActivity.class,detail).setup()){
            DetailActivity page=ctrl.get();
            android.view.View root=page.getWindow().getDecorView();
            RenderTest.snap(root,"preferred191");
            android.view.View episode=new InterfaceTest().find(root,"第1集");
            assertNotNull(episode);episode.performClick();
            android.content.Intent local=null;
            for(int n=0;n<60&&local==null;n++){idle();local=Shadows.shadowOf(page).getNextStartedActivity();}
            assertNotNull(local);assertTrue(local.getBooleanExtra("offline",false));
            assertTrue(episode.performLongClick());
            assertFalse(Shadows.shadowOf(page).getNextStartedActivity().getBooleanExtra("offline",true));
        }
        Store store=new Store(app);
        store.cache("discover:movie:热门",items);store.cache("playlist:test",items);
        store.searchHistory("测试搜索");store.toggleFavorite(items.get(0));store.remember(items.get(0),32000);
        store.putObject("preferences",new org.json.JSONObject().put("accent",3));
        File posters=new File(app.getCacheDir(),"posters");posters.mkdirs();
        File poster=new File(posters,"poster");poster.createNewFile();
        File play=new File(app.getCacheDir(),"play-current.json");play.createNewFile();
        assertTrue(store.clearAppCache(app));
        assertFalse(poster.exists());assertTrue(play.exists());
        assertTrue(store.cached("discover:movie:热门").isEmpty());assertTrue(store.cached("playlist:test").isEmpty());
        assertTrue(store.favorite(items.get(0)));assertEquals(32000,store.position(items.get(0).url));
        assertEquals(3,store.object("preferences").getInt("accent"));assertEquals("测试搜索",store.array("searches").getString(0));
        assertTrue(Offline.plan(items,done).isEmpty());
        assertTrue("retry HLS segment after transient 503",attempts.get()>=2);
        for(String path:fixtures.keySet())assertArrayEquals(path,fixtures.get(path),read(base+path));
        DataSource cached=Offline.playback(app,new DefaultHttpDataSource.Factory()).createDataSource();
        try{
            cached.open(new DataSpec(Uri.parse(base+"test.mp4")));
            ByteArrayOutputStream copy=new ByteArrayOutputStream();
            byte[] data=new byte[2048];
            for(int n;(n=cached.read(data,0,data.length))!=-1;)copy.write(data,0,n);
            assertArrayEquals(fixtures.get("test.mp4"),copy.toByteArray());
        }finally{cached.close();}
        try{read(base+"missing.mp4");fail("cache miss");}catch(IOException expected){}
        try(org.robolectric.android.controller.ActivityController<OfflineActivity> ctrl=Robolectric.buildActivity(OfflineActivity.class).setup()){
            OfflineActivity a=ctrl.get();
            for(int n=0;n<15;n++)idle();
            // Server is closed. Only matching completed episodes may enter the offline list.
            List<Download> subset=Arrays.asList(done.get(1),done.get(2));
            assertFalse(Playback.openCompleted(a,items,0,subset));
            assertTrue(Playback.openCompleted(a,Arrays.asList(items.get(2),items.get(1),items.get(0)),1,subset));
            android.content.Intent local=Shadows.shadowOf(a).getNextStartedActivity();
            assertTrue(local.getBooleanExtra("offline",false));
            assertEquals(0,local.getIntExtra("index",-1));
            org.json.JSONArray playlist=new org.json.JSONArray(Playback.read(a,local.getStringExtra("playlistFile")));
            assertEquals(2,playlist.length());assertEquals(items.get(1).url,playlist.getJSONObject(0).getString("url"));
            Catalog.Item alt=Catalog.Item.from(items.get(1).json());
            alt.trackKeys="[[0,0,1]]";alt.trackLabel="720p";
            Download original=done.get(1);
            Download variant=new Download(Offline.request(alt),original.state,original.startTimeMs,
                original.updateTimeMs,original.contentLength,original.stopReason,original.failureReason);
            assertTrue(Playback.openCompleted(a,items,1,Collections.singletonList(variant)));
            android.content.Intent adaptive=Shadows.shadowOf(a).getNextStartedActivity();
            assertEquals(alt.trackKeys,new org.json.JSONArray(Playback.read(a,adaptive.getStringExtra("playlistFile"))).getJSONObject(0).getString("trackKeys"));
            alt.trackKeys="[[0,0,2]]";
            assertFalse(Playback.openCompleted(a,Collections.singletonList(alt),0,Collections.singletonList(variant)));
            assertEquals("[]",items.get(1).trackKeys);
            RenderTest.snap(a.getWindow().getDecorView(),"offline");
            InterfaceTest spaceUi=new InterfaceTest();
            android.view.View page=a.getWindow().getDecorView();
            assertNotNull(spaceUi.find(page,"设备可用"));
            ((android.view.View)spaceUi.find(page,"离线占用").getParent().getParent()).performClick();
            android.app.Dialog sheet=org.robolectric.shadows.ShadowDialog.getLatestDialog();
            android.view.View view=sheet.getWindow().getDecorView();
            assertNotNull(spaceUi.find(view,"离线空间详情"));
            assertNotNull(spaceUi.find(view,"128 MiB"));
            RenderTest.snap(view,"storage193");
            spaceUi.find(view,"关闭").performClick();assertFalse(sheet.isShowing());
            ListViewForTest.openSecond(a);
            android.content.Intent launch=Shadows.shadowOf(a).getNextStartedActivity();
            assertNotNull(launch);assertTrue(launch.getBooleanExtra("offline",false));
            assertEquals(1,launch.getIntExtra("index",-1));
            assertEquals(3,new org.json.JSONArray(Playback.read(a,launch.getStringExtra("playlistFile"))).length());
            Offline.choose(a,items);idle();
            android.app.Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
            android.view.View root=dialog.getWindow().getDecorView();
            InterfaceTest ui=new InterfaceTest();
            assertFalse(ui.find(root,"下载 (0)").isEnabled());
            ui.find(root,"全选").performClick();assertTrue(ui.find(root,"下载 (3)").isEnabled());
            RenderTest.sheet(dialog,"selectedEpisodes");
            ui.find(root,"取消全选").performClick();assertFalse(ui.find(root,"下载 (0)").isEnabled());
            dialog.dismiss();
            multi(a,m,done);
        }
        m.removeDownload(done.get(2).request.id);
        for(Download d:done){
            for(int n=0;n<120&&m.getDownloadIndex().getDownload(d.request.id)!=null;n++)idle();
            assertNull(m.getDownloadIndex().getDownload(d.request.id));
        }
        try{read(base+"test.mp4");fail("removed");}catch(IOException expected){}
        }finally{SpeedInterfaceTest.release(m);}
    }
}
