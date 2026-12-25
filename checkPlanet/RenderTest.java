package com.wangshaojie.libretv;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import android.view.*;
import android.widget.*;
import android.graphics.*;
import org.json.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=35,application=android.app.Application.class)
public class RenderTest {
 static void sheet(android.app.Dialog d,String name)throws Exception{
   Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
   View panel=d.getWindow().getDecorView();
   int w=d.getWindow().getAttributes().width;
   if(w<1)w=350;
   panel.measure(View.MeasureSpec.makeMeasureSpec(w,1073741824),View.MeasureSpec.makeMeasureSpec(panel.getResources().getDisplayMetrics().heightPixels,View.MeasureSpec.AT_MOST));
   panel.layout(0,0,w,panel.getMeasuredHeight());
   Bitmap b=Bitmap.createBitmap(w,panel.getMeasuredHeight(),Bitmap.Config.ARGB_8888);
   panel.draw(new Canvas(b));
   try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(System.getProperty("render.dir"),name+".png"))){
      b.compress(Bitmap.CompressFormat.PNG,100,out);
   }
 }
 static void overlay(View page,android.app.Dialog dialog,String name)throws Exception{
    View panel=dialog.getWindow().getDecorView();
    int w=page.getWidth(),h=page.getHeight();
    android.view.WindowManager.LayoutParams lp=dialog.getWindow().getAttributes();
    Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
    Canvas c=new Canvas(b);page.draw(c);c.drawColor(Color.argb(Math.round(lp.dimAmount*255),0,0,0));
    c.translate((w-panel.getWidth())/2f,(lp.gravity&Gravity.VERTICAL_GRAVITY_MASK)==Gravity.BOTTOM?h-panel.getHeight()-lp.y:(h-panel.getHeight())/2f);
    panel.draw(c);
    try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(System.getProperty("render.dir"),name+".png"))){
        b.compress(Bitmap.CompressFormat.PNG,100,out);
    }
 }
 static void snap(View v,String name)throws Exception{
   org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
   android.util.DisplayMetrics m=v.getResources().getDisplayMetrics();
   int w=m.widthPixels,h=m.heightPixels;
   v.measure(View.MeasureSpec.makeMeasureSpec(w,1073741824),View.MeasureSpec.makeMeasureSpec(h,1073741824));v.layout(0,0,w,h);
   Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);v.draw(new Canvas(b));
   try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(System.getProperty("render.dir"),name+".png"))){
    b.compress(Bitmap.CompressFormat.PNG,100,out);
   }
 }
 @SuppressWarnings("unchecked")
 void run(String mode,boolean dark)throws Exception{
    Store store=new Store(RuntimeEnvironment.getApplication());
    store.putObject(OfficialSources.SYNCED_AT,new JSONObject().put("at",System.currentTimeMillis()));
    String[] names={"长夜尽头","蓝色来信","云下之城","星际来客","海岸线","春日列车","出发吧","小小宇宙","明天见","山河入梦","风起时","月亮港湾"};
    for(String k:new String[]{"movie","tv"}){
      java.util.List<Catalog.Item> samples=new java.util.ArrayList<>();
      for(int i=0;i<names.length;i++){
        Catalog.Item card=new Catalog.Item();card.title=names[i];card.rating=""+(8.9f-i%5*.1f);card.rating=card.rating.substring(0,3);
        card.category=k.equals("movie")?"电影":"剧集";card.poster="https://example.org/p"+i;
        java.lang.reflect.Field field=Images.class.getDeclaredField("memory");field.setAccessible(true);
        ((android.util.LruCache<String,Bitmap>)field.get(null)).put(card.poster,poster(i));
        samples.add(card);
      }
      store.cache(Discover.key(k,"热门"),samples);
    }
    store.putObject("preferences",new JSONObject().put("theme",dark?2:1));
    store.searchHistory("长夜尽头");store.searchHistory("蓝色来信");
    try(org.robolectric.android.controller.ActivityController<MainActivity> ctrl=Robolectric.buildActivity(MainActivity.class).setup()){
        MainActivity a=ctrl.get();View root=a.findViewById(android.R.id.content);
        java.lang.reflect.Field sky=MainActivity.class.getDeclaredField("cosmos");sky.setAccessible(true);
        OrbitArt orbit=(OrbitArt)sky.get(a);
        for(int n=0;n<250&&!orbit.ready();n++)Thread.sleep(20);
        assertTrue(orbit.ready());
        snap(root,mode);
        assertNull(findHero(root));
        assertNotNull(new InterfaceTest().find(root,"热门电影"));
        int enabled=0;
        JSONArray presets=store.array("sources");
        for(int at=0;at<presets.length();at++){JSONObject preset=presets.getJSONObject(at);if(preset.getString("type").equals("vod")&&preset.optBoolean("enabled",true))enabled++;}
        assertEquals(0,enabled);
        assertEquals(0,presets.length());
        if(mode.equals("starNight")||mode.equals("tablet")){
            java.lang.reflect.Method mine=MainActivity.class.getDeclaredMethod("mine");mine.setAccessible(true);mine.invoke(a);
            snap(root,mode+"-mine");
            InterfaceTest check=new InterfaceTest();
            assertNull(check.find(root,"我的放映厅"));
            for(String entry:new String[]{"离线缓存","我的片库","观看记录","设置"})assertNotNull(check.find(root,entry));
        }
        if(mode.equals("phone")){
         for(String s:new String[]{"showSearches","mine","settings"}){
          java.lang.reflect.Method m=MainActivity.class.getDeclaredMethod(s);m.setAccessible(true);m.invoke(a);
          snap(root,s);
         }
         InterfaceTest match=new InterfaceTest();
         assertNotNull(match.find(root,"清理应用缓存"));
         View option=match.find(root,"外观");
         while(!option.isClickable())option=(View)option.getParent();
         option.performClick();
         android.app.Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
         View panel=dialog.getWindow().getDecorView();
         assertTrue(match.find(panel,"星轨蓝").isSelected());
         sheet(dialog,"appearance");overlay(root,dialog,"appearanceOverlay");
         match.find(panel,"夜间").performClick();match.find(panel,"玫瑰粉").performClick();
         assertTrue(match.find(panel,"夜间").isSelected());assertTrue(match.find(panel,"玫瑰粉").isSelected());
         match.find(panel,"取消").performClick();
         assertEquals(0,store.object("preferences").optInt("accent"));
         java.lang.reflect.Method clear=MainActivity.class.getDeclaredMethod("clearAppCache");
         clear.setAccessible(true);clear.invoke(a);
         assertEquals(CacheActivity.class.getName(),Shadows.shadowOf(a).getNextStartedActivity().getComponent().getClassName());
         java.lang.reflect.Method input=MainActivity.class.getDeclaredMethod("editSource",int.class);
         input.setAccessible(true);input.invoke(a,-1);
         android.app.Dialog editor=org.robolectric.shadows.ShadowDialog.getLatestDialog();
         sheet(editor,"sourceEditor");editor.dismiss();
         String[] eps=new String[40];for(int x=0;x<40;x++)eps[x]="长夜尽头 · 第"+(x+1)+"集";
         android.app.Dialog many=UiDialog.episodes(a,eps,checked->{});
         sheet(many,"downloadPicker");many.dismiss();
         previewTV(a,store,root);
         java.lang.reflect.Method saved=MainActivity.class.getDeclaredMethod("saved",String.class);
         saved.setAccessible(true);saved.invoke(a,"favorites");snap(root,"emptyFavorites");
         java.util.List<Catalog.Item> samples=store.cached(Discover.key("movie","热门"));
         for(int k=0;k<4;k++){
            Catalog.Item recent=samples.get(k);recent.url="https://example.org/demo"+k+".mp4";
            recent.vodId="demo"+k;recent.source="https://example.org/";store.remember(recent,45000);
         }
         saved.invoke(a,"history");snap(root,"history");
         details(store);
         player();
         java.lang.reflect.Method show=MainActivity.class.getDeclaredMethod("appearance",int.class,int.class);
         show.setAccessible(true);show.invoke(a,1,0);
         View picker=org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView();
         match.find(picker,"夜间").performClick();match.find(picker,"琥珀橙").performClick();
         match.find(picker,"应用").performClick();
         assertEquals(4,store.object("preferences").getInt("accent"));
         assertEquals(2,store.object("preferences").getInt("theme"));
        }else if(mode.equals("narrow")){
         for(String s:new String[]{"showSearches","mine","settings"}){
          java.lang.reflect.Method m=MainActivity.class.getDeclaredMethod(s);m.setAccessible(true);m.invoke(a);
          snap(root,"narrow-"+s);
         }
        }
    }
 }
 void previewTV(MainActivity a,Store store,View root)throws Exception{
    String[] channels={"CCTV-1","CCTV-10","CCTV-13","湖南卫视","浙江卫视","东方卫视","延边卫视"};
    java.util.Set<String> titles=new java.util.HashSet<>();
    java.util.Map<Integer,java.util.List<Catalog.Item>> fixture=new java.util.TreeMap<>();
    java.util.List<Catalog.Item> demo=new java.util.ArrayList<>();
    for(int pos=0;pos<channels.length;pos++){
        Catalog.Item channel=new Catalog.Item();channel.title=channels[pos];channel.live=true;
        channel.group=pos<3?"央视":pos<6?"卫视":"地方台";channel.url="https://example.org/"+pos+".m3u8";
        demo.add(channel);titles.add(channel.title);
    }
    fixture.put(0,demo);
    assertEquals(new java.util.HashSet<>(java.util.Arrays.asList(channels)),titles);
    store.put("sources",new JSONArray());
    java.lang.reflect.Method live=MainActivity.class.getDeclaredMethod("live");live.setAccessible(true);live.invoke(a);
    java.lang.reflect.Method bind=MainActivity.class.getDeclaredMethod("liveResults",java.util.Map.class);
    bind.setAccessible(true);bind.invoke(a,fixture);
    java.lang.reflect.Field shown=MainActivity.class.getDeclaredField("shown");shown.setAccessible(true);
    assertEquals(7,((java.util.List<?>)shown.get(a)).size());snap(root,"live");
 }
 Spotlight findHero(View view){
    if(view instanceof Spotlight)return (Spotlight)view;
    if(view instanceof ViewGroup)for(int k=0;k<((ViewGroup)view).getChildCount();k++){
        Spotlight found=findHero(((ViewGroup)view).getChildAt(k));if(found!=null)return found;
    }return null;
 }
 void player()throws Exception{
    Catalog.Item item=new Catalog.Item();item.title="长夜尽头 · 第1集";item.url="https://example.org/test.mp4";
    android.content.Intent intent=new android.content.Intent(RuntimeEnvironment.getApplication(),PlayerActivity.class);
    intent.putExtra("items",new JSONArray().put(item.json()).toString());
    try(org.robolectric.android.controller.ActivityController<PlayerActivity> ctrl=Robolectric.buildActivity(PlayerActivity.class,intent).create()){
       PlayerActivity p=ctrl.get();
       for(String key:new String[]{"panel","titleBar","title"}){
           java.lang.reflect.Field f=PlayerActivity.class.getDeclaredField(key);f.setAccessible(true);
           View v=(View)f.get(p);v.setVisibility(View.VISIBLE);v.setAlpha(1);
           if(key.equals("title"))((TextView)v).setText(item.title);
       }
       snap(p.findViewById(android.R.id.content),"player");
       for(String method:new String[]{"skipOptions","pickSpeed","pickRatio"}){
           java.lang.reflect.Method action=PlayerActivity.class.getDeclaredMethod(method);
           action.setAccessible(true);action.invoke(p);
           android.app.Dialog d=org.robolectric.shadows.ShadowDialog.getLatestDialog();
           sheet(d,method);d.dismiss();
       }
    }
 }
 View gridOf(View v){
    if(v instanceof android.widget.GridView)return v;
    if(v instanceof ViewGroup)for(int k=0;k<((ViewGroup)v).getChildCount();k++){
        View found=gridOf(((ViewGroup)v).getChildAt(k));if(found!=null)return found;
    }
    return null;
 }
 void details(Store store)throws Exception{
    Catalog.Item film=store.cached(Discover.key("movie","热门")).get(0);
    film.year="2026";film.category="科幻";film.summary="漫长的冬夜中，年轻的天文学家收到一封来自未来的信。她沿着星图出发，寻找被遗忘的天文台。";film.sourceName="示例线路";film.remarks="全 12 集";film.vodId="1";
      String full=film.summary.repeat(6)+"最终章。";
    try(java.net.ServerSocket server=new java.net.ServerSocket(0,1,java.net.InetAddress.getByName("127.0.0.1"))){
      film.source="http://127.0.0.1:"+server.getLocalPort()+"/";
        Catalog.Item recent=Catalog.Item.from(film.json());recent.title=film.title+" · 第7集";recent.url="https://example.org/video7.mp4";
        store.remember(recent,754000,2700000,false);
      StringBuilder episodes=new StringBuilder();
      for(int i=1;i<=12;i++)episodes.append(i==1?"":"#").append("第"+i+"集$https://example.org/video"+i+".mp4");
      byte[] data=new JSONObject().put("list",new JSONArray().put(new JSONObject().put("vod_name",film.title).put("vod_content",full).put("vod_play_url",episodes.toString()))).toString().getBytes("UTF-8");
      Thread th=new Thread(()->{
        try(java.net.Socket socket=server.accept()){
          java.io.BufferedReader r=new java.io.BufferedReader(new java.io.InputStreamReader(socket.getInputStream()));
          String s;while((s=r.readLine())!=null&&!s.isEmpty()){}
          java.io.OutputStream out=socket.getOutputStream();
          out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: "+data.length+"\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
          out.write(data);out.flush();
        }catch(java.io.IOException ignored){}
      });th.start();
      android.content.Intent i=new android.content.Intent(RuntimeEnvironment.getApplication(),DetailActivity.class).putExtra("item",film.json().toString());
      try(org.robolectric.android.controller.ActivityController<DetailActivity> ctrl=Robolectric.buildActivity(DetailActivity.class,i).setup()){
        DetailActivity a=ctrl.get();th.join(3000);
        java.lang.reflect.Field f=DetailActivity.class.getDeclaredField("selected");f.setAccessible(true);
        for(int n=0;n<80&&((java.util.List<?>)f.get(a)).isEmpty();n++){
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(15);
        }
        assertEquals(12,((java.util.List<?>)f.get(a)).size());
        View screen=a.findViewById(android.R.id.content);snap(screen,"detail");
          InterfaceTest views=new InterfaceTest();assertNotNull(views.find(screen,full));
          assertNotNull(views.find(screen,"上次观看  ·  第7集  ·  12:34 / 45:00"));
          views.find(screen,"继续播放").performClick();
          android.content.Intent resume=Shadows.shadowOf(a).getNextStartedActivity();
          assertEquals(PlayerActivity.class.getName(),resume.getComponent().getClassName());
          assertEquals(6,resume.getIntExtra("index",-1));
        new InterfaceTest().find(screen,"选集下载").performClick();
        android.app.Dialog chooser=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        sheet(chooser,"episodes");
        View panel=chooser.getWindow().getDecorView();
        android.widget.GridView grid=(android.widget.GridView)gridOf(panel);
        assertNotNull(grid);
        grid.performItemClick(grid.getChildAt(0),0,0);
        grid.performItemClick(grid.getChildAt(1),1,1);
        assertTrue(new InterfaceTest().find(panel,"下载 (2)").isEnabled());
        sheet(chooser,"episodesTwo");overlay(screen,chooser,"downloadOverlay");
        chooser.dismiss();
      }
    }
 }
 @Test @Config(qualifiers="zh-rCN-w320dp-h640dp-port-mdpi") public void narrow()throws Exception{run("narrow",true);}
 Bitmap poster(int i){
  Bitmap b=Bitmap.createBitmap(320,480,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);
  Paint p=new Paint(3);
  int[] top={0xff151443,0xff13355d,0xff743d28,0xff031121,0xff13677d,0xff532f58,0xff17402e};
  int[] low={0xffeb714a,0xff54d4ec,0xffffd16e,0xff5892ab,0xffffdbb9,0xffeb97a2,0xffbcd67d};
  int k=i%7;
  p.setShader(new LinearGradient(0,0,70,360,top[k],low[k],Shader.TileMode.CLAMP));c.drawPaint(p);p.setShader(null);
  java.util.Random rng=new java.util.Random(i*124);
  p.setColor(0xaffffddb);for(int x=0;x<60;x++)c.drawCircle(rng.nextInt(320),rng.nextInt(200),rng.nextFloat()*1.6f,p);
  p.setColor(0xffffeac6);c.drawCircle(195-i*39%150,170+i*29%110,58+i%3*22,p);
  for(int j=0;j<3;j++){
   p.setColor(top[k]);p.setAlpha(90+j*65);Path path=new Path();path.moveTo(0,480);
   for(int x=-20;x<=360;x+=32)path.lineTo(x,(int)(310+54*j+42*Math.sin((x+i*36)/63.)-rng.nextInt(65)));
   path.lineTo(360,480);c.drawPath(path,p);
  }
  return b;
 }
 @Test @Config(qualifiers="zh-rCN-w640dp-h320dp-land-mdpi") public void shortScreen()throws Exception{
    android.app.Application app=RuntimeEnvironment.getApplication();
    try(org.robolectric.android.controller.ActivityController<android.app.Activity> ctrl=Robolectric.buildActivity(android.app.Activity.class).setup()){
        android.app.Activity a=ctrl.get();
        Ui.palette(a,new JSONObject().put("theme",2));
        String[] names=new String[150];for(int k=0;k<names.length;k++)names[k]="第 "+(k+1)+" 集";
        android.app.Dialog panel=UiDialog.episodes(a,names,x->{});
        sheet(panel,"landscape");
        View root=panel.getWindow().getDecorView();
        TextView ok=new InterfaceTest().find(root,"下载 (0)");
        int[] xy=new int[2];ok.getLocationInWindow(xy);
        assertTrue(xy[1]+ok.getHeight()<=root.getHeight());assertTrue(ok.getHeight()>0);
        panel.dismiss();
    }
 }
 @Test @Config(qualifiers="zh-rCN-w390dp-h844dp-port-mdpi") public void starNight()throws Exception{run("starNight",true);}
 @Test public void starIdentity()throws Exception{
    android.app.Application app=RuntimeEnvironment.getApplication();
    assertEquals("影小星",app.getString(R.string.app_name));
    android.graphics.drawable.AdaptiveIconDrawable launcher=(android.graphics.drawable.AdaptiveIconDrawable)app.getDrawable(R.drawable.sg_icon);
    assertNotNull(launcher.getMonochrome());
    assertNotNull(launcher.getForeground());
    Ui.palette(app,new JSONObject().put("accent",0).put("theme",1));
    assertEquals(0xff00866f,Ui.ACCENT);
    for(int size:new int[]{48,512}){
        Bitmap b=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
        android.graphics.drawable.Drawable mascot=app.getDrawable(R.drawable.xiaoxing_foreground);
        Canvas c=new Canvas(b);android.graphics.drawable.Drawable sky=app.getDrawable(R.drawable.star_space);
        sky.setBounds(0,0,size,size);sky.draw(c);
        int offset=size/4;mascot.setBounds(-offset,-offset,size+offset,size+offset);mascot.draw(c);
        assertEquals(0xfff0f9ff,b.getPixel(size/2,size/3));
        try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(System.getProperty("render.dir"),"star"+size+".png"))){
            b.compress(Bitmap.CompressFormat.PNG,100,out);
        }
    }
 }
 @Test public void palettes()throws Exception{
    android.app.Application app=RuntimeEnvironment.getApplication();
    java.util.Set<Integer> colors=new java.util.HashSet<>();
    for(int mode=1;mode<=2;mode++)for(int i=0;i<Ui.TONES.length;i++){
        Ui.palette(app,new JSONObject().put("accent",i).put("theme",mode));
        assertEquals(mode==2,Ui.night);assertTrue(colors.add(Ui.ACCENT));
    }
    Ui.palette(app,new JSONObject().put("accent",80).put("theme",1));assertEquals(0xff00866f,Ui.ACCENT);
 }
 @Test @Config(qualifiers="zh-rCN-w390dp-h844dp-port-mdpi") public void phone()throws Exception{run("phone",false);}
 @Test @Config(qualifiers="zh-rCN-sw800dp-w1280dp-h800dp-land-mdpi") public void tablet()throws Exception{run("tablet",true);}
}