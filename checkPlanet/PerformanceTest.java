package com.wangshaojie.libretv;
import android.view.View;
import android.widget.*;
import java.lang.reflect.*;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=android.app.Application.class,qualifiers="zh-rCN-w390dp-h844dp-port-mdpi")
public class PerformanceTest {
    private static long allocated()throws Exception{
        Object bean=Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null);
        return (Long)Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes",long.class).invoke(bean,Thread.currentThread().getId());
    }
    @Test public void launchAndScroll()throws Exception{
        Store store=new Store(RuntimeEnvironment.getApplication());
        store.putObject(OfficialSources.SYNCED_AT,new JSONObject().put("at",System.currentTimeMillis()));
        store.put("sources",new JSONArray());
        store.putObject("preferences",new JSONObject().put("discover","cms"));
        JSONArray favorites=new JSONArray();
        List<Catalog.Item> rows=new ArrayList<>();
        for(int n=0;n<300;n++){
            Catalog.Item it=new Catalog.Item();it.title="样本 "+n;it.url="https://example.org/"+n;it.live=true;
            it.summary="测试简介".repeat(24);favorites.put(it.json());rows.add(it);
        }
        store.put("favorites",favorites);
        for(String k:new String[]{"movie","tv"})store.cache(Discover.key(k,"热门"),rows.subList(0,6));
        long[][] data=new long[4][5];
        Method live=MainActivity.class.getDeclaredMethod("live");live.setAccessible(true);
        Field list=MainActivity.class.getDeclaredField("list"),shown=MainActivity.class.getDeclaredField("shown");
        list.setAccessible(true);shown.setAccessible(true);
        for(int i=-2;i<5;i++){
            long mem=allocated(),start=System.nanoTime();
            try(org.robolectric.android.controller.ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
                MainActivity a=c.get();View root=a.findViewById(android.R.id.content);
                root.measure(View.MeasureSpec.makeMeasureSpec(390,1073741824),View.MeasureSpec.makeMeasureSpec(844,1073741824));
                root.layout(0,0,390,844);
                if(i>=0){data[0][i]=System.nanoTime()-start;data[1][i]=allocated()-mem;}
                live.invoke(a);((List<Catalog.Item>)shown.get(a)).addAll(rows);
                ListView lv=(ListView)list.get(a);BaseAdapter adapter=(BaseAdapter)lv.getAdapter();adapter.notifyDataSetChanged();
                View view=null;mem=allocated();start=System.nanoTime();
                for(int j=0;j<80;j++)view=adapter.getView(j,view,lv);
                if(i>=0){data[2][i]=System.nanoTime()-start;data[3][i]=allocated()-mem;}
                android.widget.ImageView icon=(android.widget.ImageView)((android.view.ViewGroup)view).getChildAt(0);
                Object mark=icon.getDrawable();
                rows.get(79).title="湖南卫视";
                adapter.getView(79,view,lv);
                assertSame(mark,icon.getDrawable());
                assertEquals("湖南",((ChannelAdapter.Mark)mark).text);
                rows.get(79).title="样本 79";
                adapter.getView(79,view,lv);
                assertNotNull(new InterfaceTest().find(view,"★ 样本 79"));
            }
        }
        for(int k=0;k<4;k++){
            Arrays.sort(data[k]);
            System.out.println("VP_PERF "+new String[]{"launch_ns","launch_bytes","bind80_ns","bind80_bytes"}[k]+" "+data[k][2]+" "+Arrays.toString(data[k]));
        }
    }
}
