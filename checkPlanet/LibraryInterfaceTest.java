package com.wangshaojie.libretv;
import static org.junit.Assert.*;
import java.util.*;
import java.net.*;
import java.io.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import android.view.*;
import android.widget.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=android.app.Application.class,qualifiers="zh-rCN-w390dp-h844dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LibraryInterfaceTest {
    Store store;
    Catalog.Item episode(int n){
        Catalog.Item e=new Catalog.Item();e.title="星球之旅 · 第"+n+"集";e.year="2025";
        e.vodId="6";e.source="https://example.org/";e.url=e.source+n+".mp4";return e;
    }
    Catalog.Item title(){Catalog.Item it=episode(1);it.title="星球之旅";it.url="";return it;}
    @Before public void setup()throws Exception{
        store=new Store(RuntimeEnvironment.getApplication());
        store.putObject(OfficialSources.SYNCED_AT,new JSONObject().put("at",System.currentTimeMillis()));
        for(String type:new String[]{"movie","tv"})store.cache(Discover.key(type,"热门"),Collections.singletonList(title()));
    }
    @Test public void shelfAndGrouping()throws Exception{
        Catalog.Item a=episode(1),b=episode(2),remake=episode(3);remake.year="2001";
        store.remember(a,0,120000,true);store.remember(b,60000,120000,false);store.remember(remake,12000);
        Library l=new Library(store);assertEquals(2,l.heads().size());assertEquals(2,l.groups.get(Library.key(a)).size());
        assertEquals(100,l.percent(a));assertEquals(50,l.percent(b));assertTrue(l.historyText(a,true).contains("已看完"));
        Catalog.Item fav=episode(1);fav.title="星球之旅";fav.url="";store.toggleFavorite(fav);
        String latest=Library.latest(fav,Collections.singletonList(Arrays.asList(b,a,remake)));
        assertEquals("更新至 2 集",latest);
        Library.patch(store,fav,3,null,0);Library.patch(store,fav,0,latest,42);
        l=new Library(store);assertEquals(3,l.state(fav));assertTrue(l.shelfText(fav).contains("看到第2集"));
        assertTrue(l.shelfText(fav).contains(latest));store.toggleFavorite(fav);
        assertFalse(Library.patch(store,fav,2,latest,53));assertEquals(0,store.items("favorites").size());
    }
    @Test public void suggestionsAndSorting()throws Exception{
        assertTrue(SearchTools.suggest(store,"星球").contains("星球之旅"));
        assertTrue(SearchTools.suggest(store,"xqzl").contains("星球之旅"));
        assertTrue(SearchTools.suggest(store,"xingqiuzhilv").contains("星球之旅"));
        Catalog.Item a=episode(1),b=episode(1);b.source="https://else.example.org";assertEquals(SearchTools.key(a),SearchTools.key(b));
        b.category="电影";assertNotEquals(SearchTools.key(a),SearchTools.key(b));
        b.category="";b.year="2020";assertNotEquals(SearchTools.key(a),SearchTools.key(b));
        b.title="星球之旅";a.updated="20241021";b.updated="20250818";
        List<Catalog.Item> list=Arrays.asList(a,b);
        SearchTools.sort(list,0,b.title);assertSame(b,list.get(0));
        SearchTools.sort(list,1,b.title);assertSame(a,list.get(0));
        SearchTools.sort(list,2,b.title);assertSame(b,list.get(0));
    }
    @Test public void selectSeriesAndDelete()throws Exception{
        Catalog.Item a=episode(1),b=episode(2),another=episode(3);another.year="2020";another.title="云端来信 · 第3集";
        store.remember(a,2200,60000,false);store.remember(b,50000,60000,false);store.remember(another,25000,60000,false);
        store.toggleFavorite(b);Library.patch(store,b,1,"更新至 7 集",123);
        try(org.robolectric.android.controller.ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity main=c.get();View root=main.findViewById(android.R.id.content);
            java.lang.reflect.Method saved=MainActivity.class.getDeclaredMethod("saved",String.class);saved.setAccessible(true);
            saved.invoke(main,"favorites");RenderTest.snap(root,"shelf");
            InterfaceTest find=new InterfaceTest();
            assertNotNull(find.find(root,"正在追"));find.find(root,"想看").performClick();InterfaceTest.idle();
            assertNotNull(find.find(root,"暂无「想看」影片"));
            saved.invoke(main,"history");RenderTest.snap(root,"grouped");
            java.lang.reflect.Field f=MainActivity.class.getDeclaredField("list");f.setAccessible(true);
            GridView grid=(GridView)f.get(main);assertEquals(2,grid.getCount());
            grid.getOnItemLongClickListener().onItemLongClick(grid,grid.getChildAt(1),1,1);
            RenderTest.snap(root,"picked");assertNotNull(find.find(root,"已选 1 项"));
            find.find(root,"删除").performClick();InterfaceTest.idle();
            android.app.Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
            find.find(dialog.getWindow().getDecorView(),"删除").performClick();InterfaceTest.idle();
            assertEquals(1,store.array("history").length());assertEquals(0,store.position(a.url));
            assertEquals(0,store.position(b.url));assertEquals(25000,store.position(another.url));assertTrue(store.favorite(b));
        }
    }
    @Test public void legacyHistoryAndBackup()throws Exception{
        Catalog.Item it=episode(1);
        JSONObject original=it.json();original.remove("updated");
        store.put("favorites",new JSONArray().put(original));
        store.put("history",new JSONArray().put(original));
        store.importPositions(new JSONObject().put(it.url,31100));
        Library view=new Library(store);assertEquals(-1,view.percent(it));
        assertEquals("第1集 · 00:31",view.historyText(it,false));
        assertEquals(1,view.state(it));assertEquals(31100,store.resumePosition(it));
        Library.patch(store,it,3,null,0);store.remember(it,31100,62200,false);
        JSONObject backup=store.backup();store.clearHistory();store.toggleFavorite(it);
        assertTrue(store.restore(backup));view=new Library(store);
        assertEquals(50,view.percent(it));assertEquals(3,view.state(it));
    }
    @Test public void foregroundUpdate()throws Exception{
        try(ServerSocket server=new ServerSocket(0,2,InetAddress.getByName("127.0.0.1"))){
            String base="http://127.0.0.1:"+server.getLocalPort()+"/";
            Catalog.Item it=title();it.source=base;it.title="Demo";store.toggleFavorite(it);
            store.put("sources",new JSONArray().put(new JSONObject().put("type","vod").put("url",base).put("enabled",true)));
            Thread t=new Thread(()->{
                try(Socket s=server.accept()){
                    BufferedReader reader=new BufferedReader(new InputStreamReader(s.getInputStream()));
                    while(!reader.readLine().isEmpty()){}
                    byte[] payload="{\"list\":[{\"vod_name\":\"Demo\",\"vod_id\":\"6\",\"vod_play_url\":\"E8$https://example.org/8.mp4#E1$https://example.org/1.mp4\"}]}".getBytes("UTF-8");
                    s.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: "+payload.length+"\r\nConnection: close\r\n\r\n").getBytes());
                    s.getOutputStream().write(payload);
                }catch(IOException ignored){}
            });t.setDaemon(true);t.start();
            try(org.robolectric.android.controller.ActivityController<MainActivity> ctrl=Robolectric.buildActivity(MainActivity.class).setup()){
                MainActivity a=ctrl.get();
                java.lang.reflect.Method saved=MainActivity.class.getDeclaredMethod("saved",String.class);saved.setAccessible(true);
                saved.invoke(a,"favorites");
                for(int i=0;i<150&&!store.array("favorites").getJSONObject(0).has("checkedAt");i++){
                    Thread.sleep(15);InterfaceTest.idle();
                }
                assertEquals("更新至 8 集",store.array("favorites").getJSONObject(0).optString("latest"));
            }
        }
    }
    @Test public void checkActualMedia()throws Exception{
        try(ServerSocket server=new ServerSocket(0,5,InetAddress.getByName("127.0.0.1"))){
            String base="http://127.0.0.1:"+server.getLocalPort()+"/";
            Thread worker=new Thread(()->{
                try{
                    for(int n=0;n<4;n++)try(Socket socket=server.accept()){
                        BufferedReader r=new BufferedReader(new InputStreamReader(socket.getInputStream()));
                        String path=r.readLine();while(!r.readLine().isEmpty()){}
                        boolean detail=path.contains("ac=videolist"),valid=n<2&&!detail;
                        String payload=detail?"{\"list\":[{\"vod_name\":\"Demo\",\"vod_id\":\"6\",\"vod_play_url\":\"E1$"+base+"a.mp4\"}]}":valid?"0000ftyp0000000000000":"<html>Not a movie</html>";
                        byte[] data=payload.getBytes("UTF-8");
                        socket.getOutputStream().write(("HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Length: "+data.length+"\r\nContent-Type: "+(valid?"video/mp4":detail?"application/json":"text/html")+"\r\n\r\n").getBytes());
                        socket.getOutputStream().write(data);
                    }
                }catch(IOException ignored){}
            });worker.setDaemon(true);worker.start();
            Probe.Session probe=new Probe.Session();
            try{Catalog.Item it=episode(1);it.title="Demo";it.source=base;
                assertTrue(SearchTools.available(it,probe));assertFalse(SearchTools.available(it,probe));
            }finally{probe.cancel();}
        }
    }
}
