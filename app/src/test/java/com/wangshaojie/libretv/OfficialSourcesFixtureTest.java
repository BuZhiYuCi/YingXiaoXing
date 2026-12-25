package com.wangshaojie.libretv;
import org.json.*;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

/** 用合成清单内容验证解析与合并。 */
public class OfficialSourcesFixtureTest {
    private static final String SAMPLE="{\"name\": \"Synthetic-SourceList\", \"version\": 2, \"sources\": [{\"name\": \"vod 0\", \"url\": \"https://vod0.example.org/api.php/provide/vod\"}, {\"name\": \"vod 1\", \"url\": \"https://vod1.example.org/api.php/provide/vod\"}, {\"name\": \"vod 2\", \"url\": \"https://vod2.example.org/api.php/provide/vod\"}, {\"name\": \"vod 3\", \"url\": \"https://vod3.example.org/api.php/provide/vod\"}, {\"name\": \"vod 4\", \"url\": \"https://vod4.example.org/api.php/provide/vod\"}, {\"name\": \"vod 5\", \"url\": \"https://vod5.example.org/api.php/provide/vod\"}, {\"name\": \"vod 6\", \"url\": \"https://vod6.example.org/api.php/provide/vod\"}], \"liveSources\": [{\"name\": \"tv 0\", \"url\": \"https://tv0.example.org/list.m3u\"}, {\"name\": \"tv 1\", \"url\": \"https://tv1.example.org/list.m3u\"}, {\"name\": \"tv 2\", \"url\": \"https://tv2.example.org/list.m3u\"}, {\"name\": \"tv 3\", \"url\": \"https://tv3.example.org/list.m3u\"}, {\"name\": \"tv 4\", \"url\": \"https://tv4.example.org/list.m3u\"}, {\"name\": \"tv 5\", \"url\": \"https://tv5.example.org/list.m3u\"}, {\"name\": \"tv 6\", \"url\": \"https://tv6.example.org/list.m3u\"}, {\"name\": \"tv 7\", \"url\": \"https://tv7.example.org/list.m3u\"}, {\"name\": \"tv 8\", \"url\": \"https://tv8.example.org/list.m3u\"}]}";
    @Test public void parsesRealPublishedList()throws Exception {
        List<JSONObject> list=OfficialSources.parse(SAMPLE);
        assertEquals("合成清单应有 7 个点播源",7,count(list,"vod"));
        assertEquals("合成清单应有 9 个直播源",9,count(list,"live"));
        for(JSONObject s:list)assertTrue("地址必须是 http(s): "+s.optString("url"),s.optString("url").startsWith("https://"));
    }
    @Test public void mergesRealListIntoEmptyLocal()throws Exception {
        JSONArray local=new JSONArray();
        OfficialSources.Result r=OfficialSources.merge(local,OfficialSources.parse(SAMPLE),new HashSet<String>());
        assertEquals(16,r.added);
        assertEquals(16,local.length());
    }
    @Test public void mergingTwiceIsIdempotent()throws Exception {
        JSONArray local=new JSONArray();
        OfficialSources.merge(local,OfficialSources.parse(SAMPLE),new HashSet<String>());
        OfficialSources.Result second=OfficialSources.merge(local,OfficialSources.parse(SAMPLE),new HashSet<String>());
        assertEquals("重复同步不应新增源",0,second.added);
        assertEquals(16,local.length());
    }
    private static int count(List<JSONObject> list,String type){int n=0;for(JSONObject s:list)if(type.equals(s.optString("type")))n++;return n;}
}