package com.wangshaojie.libretv;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.json.*;
import org.junit.Test;

public class RulesTest {
    private final String a="#EXTM3U\n#EXT-X-TARGETDURATION:10\n#EXTINF:5,\na.ts\n",
        b="#EXTINF:8,\nb.ts\n#EXT-X-ENDLIST\n",
        ad="#EXT-X-CUE-OUT:6\n#EXTINF:6,\nad.ts\n#EXT-X-CUE-IN\n";
    @Test public void markedAd(){
        String result=Rules.clean(a+ad+b);
        assertEquals(a+"#EXT-X-DISCONTINUITY\n"+b,result);
    }
    @Test public void repeatedBlocks(){
        assertFalse(Rules.clean(a+ad+"#EXTINF:3,\nc.ts\n"+ad+b).contains("ad.ts"));
    }
    @Test public void neverGuessFromDiscontinuity(){
        String normal=a+"#EXT-X-DISCONTINUITY\n"+b;assertEquals(normal,Rules.clean(normal));
    }
    @Test public void brokenMarkersAndLiveArePreserved(){
        for(String input:new String[]{a+ad,a+ad.replace("CUE-IN","UNKNOWN")+b,a+ad.replace("CUE-IN","CUE-OUT")+b,
                a+"#EXT-X-CUE-IN\n"+b,a+ad.replace("#EXTINF:6,","")+b})assertEquals(input,Rules.clean(input));
    }
    @Test public void skipComplexPlaylists(){
        for(String tag:new String[]{"KEY","MAP","BYTERANGE","STREAM-INF","PART"}){
            String input=a+"#EXT-X-"+tag+":X\n"+ad+b;assertEquals(input,Rules.clean(input));
        }
    }
    @Test public void startOnlyOnce(){
        assertEquals(1,Rules.skip(900000,200,60,30,true));
        assertEquals(0,Rules.skip(900000,200,60,30,false));
        assertEquals(0,Rules.skip(900000,61000,60,30,true));
    }
    @Test public void outroBoundary(){
        assertEquals(0,Rules.skip(900000,869999,0,30,false));
        assertEquals(2,Rules.skip(900000,870000,0,30,false));
        assertEquals(0,Rules.skip(900000,900000,0,0,false));
    }
    @Test public void shortOrUnknownDuration(){
        for(long n:new long[]{-1,0,10000,120000})assertEquals(0,Rules.skip(n,1,60,30,true));
    }
    @Test public void invalidSeconds()throws Exception{
        for(int n:new int[]{-2,601,999999})assertEquals(0,Rules.seconds(new JSONObject().put("intro",n),"intro"));
        assertEquals(600,Rules.seconds(new JSONObject().put("intro",600),"intro"));
    }
    private Catalog.Item ep(String title,String year,String url){
        Catalog.Item item=new Catalog.Item();item.title=title;item.year=year;item.url=url;return item;
    }
    @Test public void matchByNameNotIndex(){
        Catalog.Item from=ep("示例 · 第2集","2024","a");
        assertEquals(1,Rules.matching(from,Arrays.asList(ep("示例 · 第3集","2024","b"),ep("示例 · 第2集","2024","c"))));
    }
    @Test public void rejectRemakeWrongEpisodeAndSameUrl(){
        Catalog.Item from=ep("示例 · 第2集","2024","a");
        assertEquals(-1,Rules.matching(from,Arrays.asList(from,ep("示例 · 第2集","2023","c"),
            ep("别名 · 第2集","2024","d"),ep("示例 · 第1集","2024","e"))));
    }
    @Test public void validateBackup()throws Exception{
        JSONObject j=new JSONObject().put("version",1).put("sources",new JSONArray());
        assertFalse(Rules.backup(j));
        j.put("favorites",new JSONArray()).put("history",new JSONArray()).put("positions",new JSONObject()).put("preferences",new JSONObject());
        assertTrue(Rules.backup(j));
        j.getJSONArray("sources").put(new JSONObject().put("url","file:///tmp"));assertFalse(Rules.backup(j));
    }
}
