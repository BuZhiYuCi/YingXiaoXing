package com.wangshaojie.libretv;
import org.junit.Test;
import org.json.*;
import static org.junit.Assert.*;
import java.util.*;
public class Sg3Test {
 @Test public void tvNames(){
    assertEquals("湖北卫视",Television.canonical("湖北卫视 HD"));
    assertEquals("湖南卫视",Television.canonical("Hunan TV (2160p)"));
    assertEquals("CCTV-1",Television.canonical("CCTV1综合"));
    assertEquals("CCTV-13",Television.canonical("CCTV-13 (720p)"));
    assertEquals("CCTV-5+",Television.canonical("CCTV-5+"));
    assertEquals("浙江卫视",Television.canonical("浙江卫视4K"));
    assertEquals("湖北经视",Television.canonical("湖北经视"));
 }
 @Test public void rejectStreams(){
    for(String label:new String[]{"美女直播","湖南卫视综艺轮播","主播解说","CCTV19","直播间","网络直播","电影合集","少儿动画轮播","某某卫视","网络电视台","CCTV5回放","Hunan News Radio","斗鱼","测试频道","地方台"})assertEquals(label,"",Television.canonical(label));
 }
 @Test public void noGroupSpoof(){
    List<Catalog.Item> tv=Television.parse("#EXTM3U\n#EXTINF:-1 group-title=\"央视\",非官方轮播\nhttps://example.org/fake\n#EXTINF:-1 group-title=\"综合\",湖北卫视\nhttps://example.org/hubei\n","https://example.org/");
    assertEquals(1,tv.size());assertEquals("卫视",tv.get(0).group);
    assertEquals(1,Television.select(tv).size());
 }
 @Test public void migration()throws Exception{
    JSONArray preset=new JSONArray();
    for(int i=0;i<7;i++)preset.put(new JSONObject().put("url","https://example.org/"+i).put("type","vod"));
    JSONArray previous=new JSONArray().put(new JSONObject().put("url","https://old.org/").put("type","vod")).put(new JSONObject().put("url","https://custom.org/").put("type","vod"));
    JSONArray result=Store.migrateSources(previous,preset,new JSONArray().put("vod:https://old.org"),Collections.singleton("vod:https://example.org/1"));
    assertEquals(7,result.length());int enabled=0;
    for(int i=0;i<7;i++)if(result.getJSONObject(i).getBoolean("enabled"))enabled++;
    assertEquals(5,enabled);assertEquals("https://custom.org/",result.getJSONObject(6).getString("url"));assertFalse(result.getJSONObject(6).getBoolean("enabled"));
 }
}
