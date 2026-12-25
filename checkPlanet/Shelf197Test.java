package com.wangshaojie.libretv;

import static org.junit.Assert.*;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.net.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class,qualifiers="zh-rCN-w390dp-h844dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class Shelf197Test {
    Application app=RuntimeEnvironment.getApplication();
    Store store=new Store(app);
    Catalog.Item series(String name,String id){
        Catalog.Item it=new Catalog.Item();it.title=name;it.source="https://example.org/";it.vodId=id;it.year="2026";
        it.category="剧集";return it;
    }
    void source(String address)throws Exception{
        store.put("sources",new JSONArray().put(new JSONObject().put("type","vod").put("enabled",true).put("url",address)));
    }
    @Before public void init()throws Exception{
        store.putObject(OfficialSources.SYNCED_AT,new JSONObject().put("at",System.currentTimeMillis()));
        for(String type:new String[]{"movie","tv"})store.cache(Discover.key(type,"热门"),Collections.singletonList(series("远方","8")));
        source("https://example.org/");
    }
    @Test public void scheduleAndDisable()throws Exception{
        JobScheduler scheduler=(JobScheduler)app.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        assertTrue(ShelfJob.configure(app,store));assertTrue(ShelfJob.configure(app,store));
        JobInfo request=scheduler.getPendingJob(ShelfJob.ID);
        assertNotNull(request);assertTrue(request.isPeriodic());assertEquals(4*3600000L,request.getIntervalMillis());
        assertEquals(JobInfo.NETWORK_TYPE_UNMETERED,request.getNetworkType());
        assertEquals(ShelfJob.class.getName(),request.getService().getClassName());
        store.putObject("preferences",new JSONObject().put("incognito",true));
        ShelfJob.configure(app,store);assertNull(scheduler.getPendingJob(ShelfJob.ID));
        store.putObject("preferences",new JSONObject().put("shelfAuto",false));
        ShelfJob.configure(app,store);assertNull(scheduler.getPendingJob(ShelfJob.ID));
    }
    @Test public void staleAndRemoved()throws Exception{
        Catalog.Item a=series("夏日来信","1"),b=series("星夜","2"),c=series("晨光","3");
        c.source="https://other.invalid";
        store.toggleFavorite(a);store.toggleFavorite(b);store.toggleFavorite(c);
        long now=System.currentTimeMillis();
        Library.patch(store,b,3,null,0);Library.patch(store,a,1,"更新至 8 集",now);
        assertTrue(ShelfUpdates.pending(store,false,now+1000).isEmpty());
        assertEquals(1,ShelfUpdates.pending(store,false,now+ShelfUpdates.PERIOD).size());
        assertEquals(1,ShelfUpdates.pending(store,true,now).size());
        assertFalse(ShelfUpdates.apply(store,a,"更新至 7 集",now,true));
        assertFalse(ShelfUpdates.apply(store,a,"",now,true));
        assertFalse(ShelfUpdates.apply(store,b,"更新至 9 集",now,true));
        assertFalse(ShelfUpdates.apply(store,c,"更新至 9 集",now,true));
        store.toggleFavorite(a);assertFalse(ShelfUpdates.apply(store,a,"更新至 10 集",now,true));assertFalse(store.favorite(a));
    }
    @Test public void backgroundAndManual()throws Exception{
        try(ServerSocket server=new ServerSocket(0,5,InetAddress.getByName("127.0.0.1"))){
            String base="http://127.0.0.1:"+server.getLocalPort()+"/";source(base);
            Catalog.Item it=series("山野来信","9");it.source=base;
            store.toggleFavorite(it);
            Thread t=new Thread(()->{
                for(int n=7;n<=8;n++)try(Socket s=server.accept()){
                    BufferedReader r=new BufferedReader(new InputStreamReader(s.getInputStream()));
                    String line=r.readLine();while(!r.readLine().isEmpty()){}
                    if(!line.contains("ids=9"))return;
                    byte[] body=("{\"list\":[{\"vod_name\":\"山野来信\",\"vod_id\":\"9\",\"vod_play_url\":\"E"+n+"$"+base+"test.mp4\"}]}").getBytes("UTF-8");
                    s.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nConnection: close\r\nContent-Length: "+body.length+"\r\n\r\n").getBytes());
                    s.getOutputStream().write(body);
                }catch(Exception ignored){}
            });t.setDaemon(true);t.start();
            org.robolectric.android.controller.ServiceController<ShelfJob> service=Robolectric.buildService(ShelfJob.class).create();
            try{
                assertTrue(service.get().onStartJob(null));
                for(int n=0;n<100&&!store.array("favorites").getJSONObject(0).has("checkedAt");n++){Thread.sleep(20);InterfaceTest.idle();}
                assertEquals("更新至 7 集",store.array("favorites").getJSONObject(0).optString("latest"));
            }finally{service.destroy();}
            store.putObject("preferences",new JSONObject().put("shelfAuto",false));
            try(org.robolectric.android.controller.ActivityController<MainActivity> ctrl=Robolectric.buildActivity(MainActivity.class).setup()){
                MainActivity a=ctrl.get();show(a);
                View root=a.findViewById(android.R.id.content);
                new InterfaceTest().find(root,"立即检查").performClick();
                for(int n=0;n<100&&!store.array("favorites").getJSONObject(0).optString("latest").equals("更新至 8 集");n++){Thread.sleep(20);InterfaceTest.idle();}
                assertEquals("更新至 8 集",store.array("favorites").getJSONObject(0).optString("latest"));
            }
        }
    }
    void show(MainActivity a)throws Exception{
        java.lang.reflect.Method m=MainActivity.class.getDeclaredMethod("saved",String.class);m.setAccessible(true);m.invoke(a,"favorites");
    }
    @Test public void stopWhileReading()throws Exception{
        try(ServerSocket server=new ServerSocket(0,5,InetAddress.getByName("127.0.0.1"))){
            String base="http://127.0.0.1:"+server.getLocalPort()+"/";source(base);
            Catalog.Item it=series("片库测试","9");it.source=base;store.toggleFavorite(it);
            org.robolectric.android.controller.ServiceController<ShelfJob> svc=Robolectric.buildService(ShelfJob.class).create();
            try{
                server.setSoTimeout(4000);
                assertTrue(svc.get().onStartJob(null));
                try(Socket socket=server.accept()){
                    assertFalse(svc.get().onStopJob(null));
                    store.toggleFavorite(it);
                    assertFalse(ShelfUpdates.eligible(store,it));
                }
                Thread.sleep(80);InterfaceTest.idle();assertEquals(0,store.array("favorites").length());
            }finally{svc.destroy();}
        }
    }
    @Test public void newEpisodesTab()throws Exception{
        long now=System.currentTimeMillis();
        for(int n=0;n<5;n++){
            Catalog.Item it=series(new String[]{"风起云间","山海之间","直到天明","拾光旅人","海岸来信"}[n],""+n);
            store.toggleFavorite(it);
            Library.patch(store,it,n==4?3:n==3?2:1,"更新至 "+(n==2?3:12)+" 集",now);
            if(n==3)continue;
            Catalog.Item ep=Catalog.Item.from(it.json());ep.url=it.source+n+".mp4";ep.title+=" · 第"+(n+1)+"集";
            store.remember(ep,32000,120000,false);
        }
        try(org.robolectric.android.controller.ActivityController<MainActivity> ctrl=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=ctrl.get();show(a);View root=a.findViewById(android.R.id.content);
            InterfaceTest.idle();RenderTest.snap(root,"shelf197");InterfaceTest ui=new InterfaceTest();
            assertNotNull(root.findViewWithTag("newEpisodes"));
            ui.find(root,"有新集").performClick();InterfaceTest.idle();
            java.lang.reflect.Field grid=MainActivity.class.getDeclaredField("list");grid.setAccessible(true);
            assertEquals(2,((GridView)grid.get(a)).getCount());
            RenderTest.snap(root,"new197");
        }
    }
}
