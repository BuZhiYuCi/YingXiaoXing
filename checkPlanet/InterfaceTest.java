package com.wangshaojie.libretv;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import android.view.*;
import android.widget.*;
import org.json.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=android.app.Application.class)
public class InterfaceTest {
  TextView find(View v,String s){
    if(v instanceof TextView&&s.contentEquals(((TextView)v).getText()))return (TextView)v;
    if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){
      TextView t=find(((ViewGroup)v).getChildAt(i),s);if(t!=null)return t;
    }
    return null;
  }
  void launch(boolean dark)throws Exception {
    Store store=new Store(RuntimeEnvironment.getApplication());
    store.putObject(OfficialSources.SYNCED_AT,new JSONObject().put("at",System.currentTimeMillis()));
    for(String key:new String[]{"movie","tv"}){
        Catalog.Item card=new Catalog.Item();card.title="sample";card.rating="8.5";
        store.cache(Discover.key(key,"热门"),java.util.Collections.singletonList(card));
    }
    store.putObject("preferences",new JSONObject().put("theme",dark?2:1));
    try(org.robolectric.android.controller.ActivityController<MainActivity> ctrl=Robolectric.buildActivity(MainActivity.class).setup()){
        MainActivity a=ctrl.get();View root=a.getWindow().getDecorView();
        assertEquals(dark?0xff080f20:0xfff3f7ff,Ui.BG);
        assertNotNull(find(root,"推荐"));
        assertNull(find(root,"今日精选"));assertEquals(dark?0xff55e4ff:0xff3154d9,Ui.ACCENT);
        assertNotNull(find(root,"热门电影"));
        if(dark)assertNotNull(find(root,"剧集热榜"));
        java.lang.reflect.Method m=MainActivity.class.getDeclaredMethod("mine");m.setAccessible(true);m.invoke(a);
        assertNotNull(find(root,"设置"));assertNull(find(root,"外观"));assertNull(find(root,"找片"));assertNotNull(find(root,"电视直播"));
        assertNotNull(find(root,"离线缓存"));assertNotNull(find(root,"观看记录"));assertNotNull(find(root,"我的片库"));
        m=MainActivity.class.getDeclaredMethod("settings");m.setAccessible(true);m.invoke(a);
        assertNotNull(find(root,"外观"));
        TextView toggle=find(root,"HLS 广告过滤");
        View target=toggle;
        while(target!=null&&!target.isClickable())target=(View)target.getParent();
        assertNotNull(target);assertTrue(target.performClick());assertTrue(store.object("preferences").optBoolean("filter"));
        assertNotNull(find(root,"HLS 广告过滤"));
        assertNull(find(root,"自动跳片头 / 片尾"));a.onBackPressed();assertNotNull(find(root,"设置"));
    }
  }
  @Test @Config(qualifiers="w390dp-h840dp-port") public void phone()throws Exception{launch(false);}
  @Test @Config(qualifiers="sw800dp-w1280dp-h800dp-land") public void tablet()throws Exception{launch(true);}

  @Test public void playerLock()throws Exception {
    Catalog.Item card=new Catalog.Item();card.title="Test";card.url="https://example.org/local.mp4";
    android.content.Intent i=new android.content.Intent(RuntimeEnvironment.getApplication(),PlayerActivity.class);
    i.putExtra("items",new JSONArray().put(card.json()).toString());
    try(org.robolectric.android.controller.ActivityController<PlayerActivity> c=Robolectric.buildActivity(PlayerActivity.class,i).create()){
        PlayerActivity p=c.get();
        View root=p.getWindow().getDecorView();
        View lock=root.findViewWithTag("touchLock");assertNotNull(lock);lock.performClick();
        java.lang.reflect.Field f=PlayerActivity.class.getDeclaredField("shield");f.setAccessible(true);
        View overlay=(View)f.get(p);assertNotNull(overlay);assertEquals(View.GONE,lock.getVisibility());overlay.performClick();assertEquals(View.VISIBLE,lock.getVisibility());assertNotNull(f.get(p));lock.performClick();assertNull(f.get(p));
    }
  }
  @Test public void mediaParser()throws Exception{
    String text="#EXTM3U\n#EXT-X-TARGETDURATION:10\n#EXTINF:8,\none.ts\n#EXT-X-CUE-OUT:7\n#EXTINF:7,\nad.ts\n#EXT-X-CUE-IN\n#EXTINF:6,\ntwo.ts\n#EXT-X-ENDLIST\n";
    androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist parsed=(androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist)new CueParser().createPlaylistParser().parse(android.net.Uri.parse("https://example.org/test.m3u8"),new java.io.ByteArrayInputStream(text.getBytes("UTF-8")));
    assertEquals(2,parsed.segments.size());assertEquals(14000000,parsed.durationUs);
  }

  @Test public void longPressAndBrightness()throws Exception{
    Catalog.Item card=new Catalog.Item();card.title="test";card.url="https://example.org/test.mp4";
    android.content.Intent i=new android.content.Intent(RuntimeEnvironment.getApplication(),PlayerActivity.class);
    i.putExtra("items",new JSONArray().put(card.json()).toString());
    try(org.robolectric.android.controller.ActivityController<PlayerActivity> c=Robolectric.buildActivity(PlayerActivity.class,i).create()){
        PlayerActivity p=c.get();
        java.lang.reflect.Field player=PlayerActivity.class.getDeclaredField("player");player.setAccessible(true);
        float[] speed={1f};boolean[] playing={true};long[] pos={15000L};
        Object stub=java.lang.reflect.Proxy.newProxyInstance(p.getClassLoader(),new Class[]{androidx.media3.exoplayer.ExoPlayer.class},(proxy,m,args)->{
            if(m.getName().equals("isPlaying")||m.getName().equals("getPlayWhenReady"))return playing[0];
            if(m.getName().equals("setPlayWhenReady"))playing[0]=(Boolean)args[0];
            if(m.getName().equals("getCurrentPosition"))return pos[0];
            if(m.getName().equals("seekTo"))pos[0]=(Long)args[0];
            if(m.getName().equals("setPlaybackSpeed"))speed[0]=(float)args[0];
            if(m.getReturnType()==boolean.class)return false;
            if(m.getReturnType()==long.class)return 0L;
            if(m.getReturnType()==int.class)return 0;
            return null;
        });
        player.set(p,stub);
        java.lang.reflect.Field field=PlayerActivity.class.getDeclaredField("root");field.setAccessible(true);
        View root=(View)field.get(p);root.layout(0,0,800,1000);
        java.lang.reflect.Method touch=PlayerActivity.class.getDeclaredMethod("onVideoTouch",View.class,MotionEvent.class);
        touch.setAccessible(true);
        touch.invoke(p,root,MotionEvent.obtain(0,0,0,700,500,0));
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(520));
        assertEquals(3f,speed[0],.001);
        touch.invoke(p,root,MotionEvent.obtain(0,530,1,700,500,0));assertEquals(1f,speed[0],.001);
        touch.invoke(p,root,MotionEvent.obtain(0,0,0,100,500,0));
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1500));
        assertFalse(playing[0]);
        touch.invoke(p,root,MotionEvent.obtain(0,0,1,100,500,0));
        assertTrue(playing[0]);assertEquals(12000L,pos[0]);
        for(int k=0;k<2;k++){
            for(int n=0;n<2;n++){
                touch.invoke(p,root,MotionEvent.obtain(0,0,0,333,300,0));
                touch.invoke(p,root,MotionEvent.obtain(0,0,1,333,300,0));
            }
            assertEquals(k==1,playing[0]);assertEquals(12000L,pos[0]);
        }
        touch.invoke(p,root,MotionEvent.obtain(0,550,0,100,500,0));
        touch.invoke(p,root,MotionEvent.obtain(0,600,2,100,200,0));
        assertTrue(p.getWindow().getAttributes().screenBrightness>0);
        touch.invoke(p,root,MotionEvent.obtain(0,610,1,100,200,0));
        player.set(p,null);
    }
  }

  @Test public void fallbackSameEpisodeAndResume()throws Exception{
    java.net.ServerSocket server=new java.net.ServerSocket(0,1,java.net.InetAddress.getByName("127.0.0.1"));
    JSONObject row=new JSONObject().put("vod_name","Example").put("vod_year","2026").put("vod_id","2")
         .put("vod_play_url","E1$https://example.org/1.mp4#E2$https://example.org/2.mp4");
    byte[] bytes=new JSONObject().put("list",new JSONArray().put(row)).toString().getBytes("UTF-8");
    new Thread(()->{
        try(java.net.Socket client=server.accept()){
            java.io.BufferedReader r=new java.io.BufferedReader(new java.io.InputStreamReader(client.getInputStream()));
            String s;while((s=r.readLine())!=null&&!s.isEmpty()){}
            java.io.OutputStream out=client.getOutputStream();
            out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: "+bytes.length+"\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
            out.write(bytes);out.flush();
        }catch(java.io.IOException ignored){}
    }).start();
    Catalog.Item original=new Catalog.Item();original.title="Example · E2";original.url="https://example.org/old.mp4";original.year="2026";
    Catalog.Item alt=new Catalog.Item();alt.source="http://127.0.0.1:"+server.getLocalPort()+"/";alt.vodId="2";
    android.content.Intent i=new android.content.Intent(RuntimeEnvironment.getApplication(),PlayerActivity.class);
    i.putExtra("items",new JSONArray().put(original.json()).toString()).putExtra("alternatives",new JSONArray().put(alt.json()).toString());
    try(org.robolectric.android.controller.ActivityController<PlayerActivity> c=Robolectric.buildActivity(PlayerActivity.class,i).create()){
        PlayerActivity p=c.get();java.util.List<Long> seeks=new java.util.ArrayList<>();
        java.lang.reflect.Field player=PlayerActivity.class.getDeclaredField("player");player.setAccessible(true);
        player.set(p,java.lang.reflect.Proxy.newProxyInstance(p.getClassLoader(),new Class[]{androidx.media3.exoplayer.ExoPlayer.class},(proxy,m,args)->{
            if(m.getName().equals("getCurrentPosition"))return 45600L;
            if(m.getName().equals("seekTo"))seeks.add((Long)args[0]);
            if(m.getReturnType()==boolean.class)return false;
            if(m.getReturnType()==long.class)return 0L;
            if(m.getReturnType()==int.class)return 0;
            return null;
        }));
        java.lang.reflect.Method start=PlayerActivity.class.getDeclaredMethod("trySwitch");start.setAccessible(true);
        assertEquals(true,start.invoke(p));
        java.lang.reflect.Field job=PlayerActivity.class.getDeclaredField("switching");job.setAccessible(true);
        ((java.util.concurrent.Future<?>)job.get(p)).get(7,java.util.concurrent.TimeUnit.SECONDS);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        java.lang.reflect.Field idx=PlayerActivity.class.getDeclaredField("index");idx.setAccessible(true);
        assertEquals(1,idx.getInt(p));assertTrue(seeks.contains(45600L));
        player.set(p,null);
    }finally{server.close();}
  }

  static View findDescription(View v,String value){
    if(value.contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))return v;
    if(v instanceof ViewGroup){
        ViewGroup g=(ViewGroup)v;
        for(int i=0;i<g.getChildCount();i++){
            View found=findDescription(g.getChildAt(i),value);if(found!=null)return found;
        }
    }
    return null;
  }
  void collectInputs(View v,java.util.List<EditText> fields){
    if(v instanceof EditText)fields.add((EditText)v);
    if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)collectInputs(((ViewGroup)v).getChildAt(i),fields);
  }
  static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
  void confirm(String name){
    idle();android.app.Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
    assertNotNull(dialog);TextView yes=find(dialog.getWindow().getDecorView(),name);assertNotNull(yes);yes.performClick();idle();
  }
  @Test public void playerPreferences()throws Exception{
    Catalog.Item card=new Catalog.Item();card.title="示例";card.url="https://example.org/a.mp4";
    android.content.Intent i=new android.content.Intent(RuntimeEnvironment.getApplication(),PlayerActivity.class);
    i.putExtra("items",new JSONArray().put(card.json()).toString());
    try(org.robolectric.android.controller.ActivityController<PlayerActivity> c=Robolectric.buildActivity(PlayerActivity.class,i).create()){
        PlayerActivity p=c.get();find(p.getWindow().getDecorView(),"片头片尾").performClick();idle();
        android.app.Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        java.util.List<EditText> fields=new java.util.ArrayList<>();collectInputs(dialog.getWindow().getDecorView(),fields);
        assertEquals(2,fields.size());fields.get(0).setText("65");fields.get(1).setText("92");confirm("保存");
        JSONObject prefs=new Store(p).object("preferences");
        assertEquals(65,prefs.getInt("intro"));assertEquals(92,prefs.getInt("outro"));
    }
  }
  @Test public void continuity()throws Exception{
    Store store=new Store(RuntimeEnvironment.getApplication());
    Catalog.Item a=new Catalog.Item();a.title="示例 第二季 · 第03集";a.year="2025";a.url="https://example.org/a";
    store.remember(a,23456);
    Catalog.Item b=Catalog.Item.from(a.json());b.url="https://example.org/b";
    assertEquals(23456,store.resumePosition(b));assertEquals(3,Rules.number(b));
    b.year="2019";assertEquals(0,store.resumePosition(b));b.year=a.year;
    b.title="示例 第二季 · 第04集";assertEquals(0,store.resumePosition(b));
    b.title="示例 第一季 · 第03集";assertEquals(0,store.resumePosition(b));
    assertEquals(0,Rules.resumePoint(994000,1000000));assertEquals(45000,Rules.resumePoint(45000,1000000));
  }
  @Test public void privateMode()throws Exception{
    Store store=new Store(RuntimeEnvironment.getApplication());
    Catalog.Item item=new Catalog.Item();item.url="https://example.org/a.mp4";item.title="a";
    store.searchHistory("first");store.remember(item,4567);
    store.putObject("preferences",new JSONObject().put("incognito",true));
    store.searchHistory("second");store.remember(item,6789);
    assertEquals(4567,store.position(item.url));assertEquals("first",store.array("searches").getString(0));
    item.url="https://example.org/b.mp4";store.remember(item,5000);
    assertEquals(1,store.array("history").length());assertEquals(0,store.position(item.url));
    store.putObject("preferences",new JSONObject());
  }
  @Test public void historyActions()throws Exception{
    Store store=new Store(RuntimeEnvironment.getApplication());store.searchHistory("first");store.searchHistory("second");
    for(String k:new String[]{"movie","tv"}){
        Catalog.Item film=new Catalog.Item();film.title="Test";store.cache(Discover.key(k,"热门"),java.util.Collections.singletonList(film));
    }
    for(String s:new String[]{"one","two"}){
        Catalog.Item entry=new Catalog.Item();entry.title=s;entry.url="https://example.org/"+s;store.remember(entry,3200);
    }
    try(org.robolectric.android.controller.ActivityController<MainActivity> ctrl=Robolectric.buildActivity(MainActivity.class).setup()){
        MainActivity a=ctrl.get();View root=a.getWindow().getDecorView();
        java.util.List<EditText> fields=new java.util.ArrayList<>();collectInputs(root,fields);
        fields.get(0).performClick();idle();
        assertNotNull(find(root,"搜索记录"));findDescription(root,"删除搜索记录：second").performClick();
        assertEquals(1,store.array("searches").length());find(root,"全部清理").performClick();confirm("清空");
        assertEquals(0,store.array("searches").length());find(root,"收起").performClick();
        findDescription(root,"观看记录").performClick();idle();
        android.util.DisplayMetrics m=root.getResources().getDisplayMetrics();
        root.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels,1073741824),View.MeasureSpec.makeMeasureSpec(m.heightPixels,1073741824));
        root.layout(0,0,m.widthPixels,m.heightPixels);
        View one=findDescription(root,"删除观看记录：one");assertNotNull(one);one.performClick();confirm("删除");
        assertEquals(1,store.array("history").length());assertEquals(0,store.position("https://example.org/one"));
        find(root,"清空记录").performClick();confirm("清空");
        assertEquals(0,store.array("history").length());assertEquals(0,store.position("https://example.org/two"));
    }
  }
}
