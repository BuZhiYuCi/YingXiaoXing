package com.wangshaojie.libretv;

import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import org.robolectric.*;
import org.robolectric.annotation.*;
import android.view.*;
import android.widget.*;
import org.json.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=android.app.Application.class,qualifiers="zh-rCN-sw800dp-w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TabletInterfaceTest {
 @Test public void sideControls()throws Exception{
    JSONArray array=new JSONArray();
    for(int n=1;n<=32;n++){
        Catalog.Item it=new Catalog.Item();it.title="云下之城 · 第"+n+"集";it.year="2026";
        it.summary="旧城的列车站重新开放，三位年轻人沿着一张老地图，寻找消失在山谷中的村落。";
        it.url="https://example.org/"+n+".mp4";it.sourceName="示例片源";it.line="高清线路";
        array.put(it.json());
    }
    android.content.Intent i=new android.content.Intent(RuntimeEnvironment.getApplication(),PlayerActivity.class);
    i.putExtra("items",array.toString()).putExtra("index",4);
    try(org.robolectric.android.controller.ActivityController<PlayerActivity> c=Robolectric.buildActivity(PlayerActivity.class,i).create()){
        PlayerActivity p=c.get();View root=p.findViewById(android.R.id.content);
        InterfaceTest ui=new InterfaceTest();
        java.lang.reflect.Method panel=PlayerActivity.class.getDeclaredMethod("showPanel",boolean.class);panel.setAccessible(true);
        panel.invoke(p,false);Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(450,java.util.concurrent.TimeUnit.MILLISECONDS);
        RenderTest.snap(root,"tabletPlayer");
        assertNotNull(ui.find(root,"正在播放  ·  第5集    5 / 32"));
        ui.find(root,"信息").performClick();InterfaceTest.idle();
        assertNotNull(ui.find(root,"2026  ·  示例片源 · 高清线路"));RenderTest.snap(root,"tabletInfo");
        ui.find(root,"线路").performClick();InterfaceTest.idle();assertNotNull(ui.find(root,"切换同集线路"));
        ui.find(root,"锁定当前线路").performClick();assertNotNull(ui.find(root,"解除线路锁定"));
        ui.find(root,"收起侧栏 · 全屏播放").performClick();InterfaceTest.idle();assertNull(ui.find(root,"切换同集线路"));
        assertNotEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,p.getRequestedOrientation());
        p.onKeyUp(KeyEvent.KEYCODE_BACK,new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK));
        assertNotNull(ui.find(root,"切换同集线路"));
    }
 }
}
