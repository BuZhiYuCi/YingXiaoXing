package com.wangshaojie.libretv;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import org.robolectric.*;
import org.robolectric.annotation.*;
import android.view.View;
import org.json.*;
import java.util.*;
import java.lang.reflect.*;
import java.text.SimpleDateFormat;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=android.app.Application.class,qualifiers="zh-rCN-w390dp-h844dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TvInterfaceTest {
    @Test public void routeHandoff()throws Exception{
        android.app.Application app=RuntimeEnvironment.getApplication();
        List<Catalog.Item> raw=Television.parse("#EXTM3U\n#EXTINF:-1,CCTV1\na\n#EXTINF:-1,CCTV1\nb\n#EXTINF:-1,CCTV2\nc","https://example.org/test");
        List<Catalog.Item> list=Television.merge(Collections.singletonList(raw),new JSONObject());
        try(org.robolectric.android.controller.ActivityController<MainActivity> ctrl=Robolectric.buildActivity(MainActivity.class).setup()){
            Playback.open(ctrl.get(),list,0);
            android.content.Intent intent=Shadows.shadowOf(app).getNextStartedActivity();
            JSONArray arr=new JSONArray(Playback.read(app,intent.getStringExtra("playlistFile")));
            assertEquals(2,arr.length());assertEquals(1,TvRoute.read(arr.getJSONObject(0)).tvRoutes.size());
            try(org.robolectric.android.controller.ActivityController<PlayerActivity> c=Robolectric.buildActivity(PlayerActivity.class,intent).create()){
                PlayerActivity player=c.get();
                View root=player.findViewById(android.R.id.content);
                InterfaceTest ui=new InterfaceTest();
                assertNotNull(ui.find(root,"频道"));assertNotNull(ui.find(root,"线路"));
                ui.find(root,"线路").performClick();
                android.app.Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
                assertNotNull(dialog);RenderTest.sheet(dialog,"routes160");
            }
        }
    }
    @Test public void preview()throws Exception{
        Store store=new Store(RuntimeEnvironment.getApplication());
        store.putObject(OfficialSources.SYNCED_AT,new JSONObject().put("at",System.currentTimeMillis()));
        store.put("sources",new JSONArray());
        List<Catalog.Item> channels=Television.parse("#EXTM3U\n#EXTINF:-1,CCTV1\n1\n#EXTINF:-1,CCTV1\n2\n#EXTINF:-1,湖南卫视\n3\n#EXTINF:-1,湖北卫视\n4\n#EXTINF:-1,武汉新闻综合\n5\n","https://example.org/test");
        store.remember(channels.get(2),0);
        try(org.robolectric.android.controller.ActivityController<MainActivity> ctrl=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=ctrl.get();View root=a.findViewById(android.R.id.content);
            Method live=MainActivity.class.getDeclaredMethod("live");live.setAccessible(true);live.invoke(a);
            SimpleDateFormat fmt=new SimpleDateFormat("yyyyMMddHHmmss Z",Locale.US);
            long now=System.currentTimeMillis();
            String a1=fmt.format(new Date(now-60000)),b=fmt.format(new Date(now+600000)),c=fmt.format(new Date(now+3600000));
            String xml="<tv><programme channel=\"CCTV-1\" start=\""+a1+"\" stop=\""+b+"\"><title>早间新闻（示例）</title></programme>"+
                "<programme channel=\"CCTV-1\" start=\""+b+"\" stop=\""+c+"\"><title>城市风景（示例）</title></programme></tv>";
            Field guide=MainActivity.class.getDeclaredField("guide");guide.setAccessible(true);guide.set(a,TvGuide.parse(xml,"https://example.org/guide"));
            Method bind=MainActivity.class.getDeclaredMethod("liveResults",Map.class);
            bind.setAccessible(true);bind.invoke(a,Collections.singletonMap(0,channels));
            RenderTest.snap(root,"live160");
            InterfaceTest ui=new InterfaceTest();View recent=ui.find(root,"最近观看");assertNotNull(recent);recent.performClick();
            Field f=MainActivity.class.getDeclaredField("shown");f.setAccessible(true);
            List<?> shown=(List<?>)f.get(a);assertEquals(1,shown.size());assertEquals("湖南卫视",((Catalog.Item)shown.get(0)).title);
            ui.find(root,"节目单").performClick();
            assertNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog());
            android.app.Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
            View form=dialog.getWindow().getDecorView();
            java.util.List<android.widget.EditText> inputs=new java.util.ArrayList<>();
            ui.collectInputs(form,inputs);
            assertEquals("",inputs.get(0).getText().toString());
            inputs.get(0).setText("https://example.org/guide.xml");
            RenderTest.sheet(dialog,"guide198");
            ui.find(form,"清空地址 · 保存后关闭").performClick();
            ui.find(form,"保存并刷新").performClick();
            assertEquals("",store.object("tvGuide").getString("address"));
        }
    }
}
