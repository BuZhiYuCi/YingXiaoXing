package com.wangshaojie.libretv;
import static org.junit.Assert.*;
import android.app.Application;
import android.view.View;
import android.widget.EditText;
import android.net.*;
import java.net.*;
import java.util.*;
import java.io.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class,qualifiers="zh-rCN-w390dp-h844dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class Search196Test {
    Application app=RuntimeEnvironment.getApplication();
    Store store=new Store(app);
    private void network(int type){
        ConnectivityManager cm=(ConnectivityManager)app.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
        Shadows.shadowOf(cm).setActiveNetworkInfo(org.robolectric.shadows.ShadowNetworkInfo.newInstance(
            NetworkInfo.DetailedState.CONNECTED,type,0,true,true));
    }
    @Test public void fallback(){
        assertTrue(Mandarin.matches(app.getAssets(),"星球之旅2","xqzl2"));
        assertTrue(Mandarin.matches(app.getAssets(),"星球之旅2","xingqiuzhilv2"));
        assertFalse(Mandarin.matches(app.getAssets(),"星球之旅","abcd"));
        assertTrue(SearchTools.suggest(store,"yhzm",Arrays.asList("银河之梦")).contains("银河之梦"));
    }
    @Test public void countSources(){
        Catalog.Item a=new Catalog.Item(),b=new Catalog.Item(),c=new Catalog.Item();
        a.source=b.source="a";b.vodId="2";c.source="c";
        List<Catalog.Item> unique=SearchChecks.distinct(Arrays.asList(a,b,c));
        assertEquals(2,unique.size());assertSame(b,unique.get(0));
        assertEquals("3 源 · 未测",SearchChecks.label(0,0,3));
        assertEquals("1 可达 · 测 2/3",SearchChecks.label(1,2,3));
        network(ConnectivityManager.TYPE_MOBILE);assertFalse(SearchChecks.allowed(app));
    }
    private Object get(MainActivity activity,String field)throws Exception{
        java.lang.reflect.Field f=MainActivity.class.getDeclaredField(field);f.setAccessible(true);return f.get(activity);
    }
    @Test public void automaticAndHints()throws Exception{
        network(ConnectivityManager.TYPE_WIFI);assertTrue(SearchChecks.allowed(app));
        store.putObject(OfficialSources.SYNCED_AT,new JSONObject().put("at",System.currentTimeMillis()));
        Catalog.Item local=new Catalog.Item();local.title="星球之旅";
        for(String type:new String[]{"movie","tv"})store.cache(Discover.key(type,"热门"),Collections.singletonList(local));
        try(ServerSocket server=new ServerSocket(0,20,InetAddress.getByName("127.0.0.1"))){
            String base="http://127.0.0.1:"+server.getLocalPort()+"/";
            JSONArray sources=new JSONArray();
            for(int n=0;n<3;n++)sources.put(new JSONObject().put("url",base+"src"+n).put("type","vod").put("name","测试 "+n).put("enabled",true));
            store.put("sources",sources);
            java.util.concurrent.atomic.AtomicInteger requests=new java.util.concurrent.atomic.AtomicInteger();
            Thread t=new Thread(()->{
                while(!server.isClosed())try(Socket s=server.accept()){
                    BufferedReader in=new BufferedReader(new InputStreamReader(s.getInputStream()));
                    String path=in.readLine();while(!in.readLine().isEmpty()){}
                    boolean media=path.contains("film.mp4");
                    if(media)requests.incrementAndGet();
                    JSONArray items=new JSONArray();
                    String[] titles={"银河之梦","银河之梦第二季","银河之梦前传","银河之梦特别篇"};
                    for(int n=0;n<4;n++)if(!path.contains("ids=")||path.contains("ids="+n))
                        items.put(new JSONObject().put("vod_name",titles[n]).put("vod_year","2025").put("vod_id",""+n).put("vod_play_url","第1集$"+base+"film.mp4"));
                    byte[] payload=(media?"0000ftyp0000000000000":new JSONObject().put("list",items).toString()).getBytes("UTF-8");
                    s.getOutputStream().write(("HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Length: "+payload.length+"\r\nContent-Type: "+(media?"video/mp4":"application/json")+"\r\n\r\n").getBytes());
                    s.getOutputStream().write(payload);
                }catch(Exception ignored){}
            });t.setDaemon(true);t.start();
            try(org.robolectric.android.controller.ActivityController<MainActivity> ctrl=Robolectric.buildActivity(MainActivity.class).setup()){
                MainActivity a=ctrl.get();
                java.lang.reflect.Method search=MainActivity.class.getDeclaredMethod("namedSearch",String.class);search.setAccessible(true);
                search.invoke(a,"银河");
                List<Catalog.Item> cards=(List<Catalog.Item>)get(a,"shown");
                for(int n=0;n<180;n++){
                    Thread.sleep(20);InterfaceTest.idle();
                    if(requests.get()>=6&&get(a,"sampling")==null)break;
                }
                assertEquals(4,cards.size());assertEquals(6,requests.get());
                assertEquals("2 可达 · 测 2/3",cards.get(0).remarks);assertEquals("3 源 · 未测",cards.get(3).remarks);
                View root=a.getWindow().getDecorView();RenderTest.snap(root,"sources196");
                ((EditText)get(a,"query")).setText("yhzm");
                Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(250,java.util.concurrent.TimeUnit.MILLISECONDS);
                for(int n=0;n<100&&((View)get(a,"hintRail")).getVisibility()!=View.VISIBLE;n++){Thread.sleep(20);InterfaceTest.idle();}
                assertEquals(View.VISIBLE,((View)get(a,"hintRail")).getVisibility());RenderTest.snap(root,"suggest196");
                store.putObject("preferences",new JSONObject().put("incognito",true));search.invoke(a,"银河");
                for(int n=0;n<60;n++){Thread.sleep(10);InterfaceTest.idle();}
                assertEquals(6,requests.get());assertEquals("3 源 · 未测",cards.get(0).remarks);
                store.putObject("preferences",new JSONObject().put("autoCheckSources",false));search.invoke(a,"银河");
                for(int n=0;n<60;n++){Thread.sleep(10);InterfaceTest.idle();}
                assertEquals(6,requests.get());assertEquals("3 源 · 未测",cards.get(0).remarks);
                java.lang.reflect.Method sample=MainActivity.class.getDeclaredMethod("sampleSources",Catalog.Item.class);
                sample.setAccessible(true);sample.invoke(a,cards.get(0));
                for(int n=0;n<100&&get(a,"sampling")!=null;n++){Thread.sleep(15);InterfaceTest.idle();}
                assertEquals("3 可达 · 已测 3",cards.get(0).remarks);assertEquals(9,requests.get());
            }
        }
    }
}
