package com.wangshaojie.libretv;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import org.robolectric.*;
import org.robolectric.annotation.*;
import android.content.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import org.json.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=android.app.Application.class,qualifiers="zh-rCN-w390dp-h844dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class Release170Test {
    Context app;Store store;InterfaceTest ui=new InterfaceTest();
    Catalog.Item film(int n){
        Catalog.Item it=new Catalog.Item();it.title="穿越遥远星系的旅行者与失落的星球 第"+n+"部 · 第3集";
        it.summary="漫长的冬夜中，年轻的天文学家收到一封来自未来的信。她沿着星图出发，寻找被遗忘的天文台。".repeat(5)+"故事结尾。";
        it.url="https://example.org/"+n+".mp4";it.year="2026";return it;
    }
    @Before public void setup()throws Exception{
        app=RuntimeEnvironment.getApplication();store=new Store(app);
        store.putObject(OfficialSources.SYNCED_AT,new JSONObject().put("at",System.currentTimeMillis()));
        for(String type:new String[]{"movie","tv"})store.cache(Discover.key(type,"热门"),Collections.singletonList(film(1)));
        store.remember(film(1),754000,2700000,false);
        for(int i=1;i<=4;i++)store.toggleFavorite(film(i));
    }
    @Test public void detailFirstAndResume()throws Exception{
        try(org.robolectric.android.controller.ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();
            Method saved=MainActivity.class.getDeclaredMethod("saved",String.class);saved.setAccessible(true);
            Field f=MainActivity.class.getDeclaredField("list");f.setAccessible(true);
            for(String page:new String[]{"favorites","history"}){
                saved.invoke(a,page);GridView grid=(GridView)f.get(a);
                grid.performItemClick(null,0,0);
                Intent i=Shadows.shadowOf(a).getNextStartedActivity();
                assertEquals(DetailActivity.class.getName(),i.getComponent().getClassName());
                try(org.robolectric.android.controller.ActivityController<DetailActivity> detail=Robolectric.buildActivity(DetailActivity.class,i).setup()){
                    DetailActivity d=detail.get();View root=d.findViewById(android.R.id.content);
                    RenderTest.snap(root,"resume170");
                    assertNotNull(ui.find(root,"上次观看  ·  第3集  ·  12:34 / 45:00"));
                    TextView intro=(TextView)ui.find(root,film(1).summary);assertNotNull(intro);
                    assertTrue(intro.getLineCount()>3);assertNull(Shadows.shadowOf(d).getNextStartedActivity());
                    ui.find(root,"继续播放").performClick();
                    Intent playback=Shadows.shadowOf(d).getNextStartedActivity();
                    assertEquals(PlayerActivity.class.getName(),playback.getComponent().getClassName());
                    Catalog.Item ep=Catalog.Item.from(new JSONArray(Playback.read(d,playback.getStringExtra("playlistFile"))).getJSONObject(0));
                    assertEquals(754000,store.resumePosition(ep));
                }
            }
        }
    }
    @Test public void batchRemove()throws Exception{
        try(org.robolectric.android.controller.ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();View root=a.findViewById(android.R.id.content);
            Method saved=MainActivity.class.getDeclaredMethod("saved",String.class);saved.setAccessible(true);saved.invoke(a,"favorites");
            Field f=MainActivity.class.getDeclaredField("list");f.setAccessible(true);GridView grid=(GridView)f.get(a);
            RenderTest.snap(root,"shelf170");ui.find(root,"批量管理").performClick();
            ui.find(root,"全选").performClick();assertNotNull(ui.find(root,"已选 4"));
            grid.performItemClick(null,2,2);grid.performItemClick(null,3,3);
            RenderTest.snap(root,"manage170");assertNotNull(ui.find(root,"已选 2"));
            ui.find(root,"删除").performClick();InterfaceTest.idle();assertEquals(4,store.items("favorites").size());
            android.app.Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
            ui.find(dialog.getWindow().getDecorView(),"删除").performClick();InterfaceTest.idle();
            assertEquals(2,store.items("favorites").size());assertTrue(store.favorite(film(3)));assertFalse(store.favorite(film(1)));
            assertEquals(754000,store.position(film(1).url));
        }
    }
    @Test public void cachePageOnlyClearsOnRequest()throws Exception{
        File dir=new File(app.getCacheDir(),"posters");dir.mkdirs();
        File tmp=new File(dir,"fixture");try(RandomAccessFile f=new RandomAccessFile(tmp,"rw")){f.setLength(3423421);}
        store.putObject("routeStats",new JSONObject().put("route","sample"));
        store.cache("playlist:test",Collections.singletonList(film(1)));
        assertTrue(store.cacheUsage(app)[0]>=3423421);
        try(org.robolectric.android.controller.ActivityController<CacheActivity> c=Robolectric.buildActivity(CacheActivity.class).setup()){
            CacheActivity a=c.get();View root=a.findViewById(android.R.id.content);
            View clear=ui.find(root,"清理应用缓存");
            for(int n=0;n<100&&!clear.isEnabled();n++){Thread.sleep(10);InterfaceTest.idle();}
            assertTrue(clear.isEnabled());assertTrue(tmp.exists());RenderTest.snap(root,"cache170");
            clear.performClick();
            for(int n=0;n<100&&ui.find(root,"清理完成，离线视频已保留")==null;n++){Thread.sleep(10);InterfaceTest.idle();}
            assertNotNull(ui.find(root,"清理完成，离线视频已保留"));assertFalse(tmp.exists());
            assertArrayEquals(new long[4],store.cacheUsage(app));assertEquals(754000,store.position(film(1).url));assertEquals(4,store.items("favorites").size());
        }
    }
    @Test public void freshInstallHasNoPresets()throws Exception{
        assertEquals(0,new Store(app).array("sources").length());
        assertEquals("",new Store(app).object("tvGuide").optString("address"));
    }
    @Test public void upgradeLeavesExistingSourcesUnchanged()throws Exception{
        JSONArray before=new JSONArray()
            .put(new JSONObject().put("type","vod").put("url","https://example.org/cms").put("enabled",true))
            .put(new JSONObject().put("type","live").put("url","https://example.org/tv.m3u").put("enabled",false).put("official",true));
        store.put("sources",before);
        for(boolean migrated:new boolean[]{false,true}){
            store.syncEditor().putBoolean("presets-sg3",migrated).remove("tv-preset-170").apply();
            assertEquals(before.toString(),new Store(app).array("sources").toString());
        }
    }
}
