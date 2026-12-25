package com.wangshaojie.libretv;

import org.junit.*;
import static org.junit.Assert.*;
import java.util.*;
import org.json.*;

public class SyncDataTest {
    final Store from=new Store(new StoreHistoryTest.MemPrefs()),to=new Store(new StoreHistoryTest.MemPrefs());
    final Catalog.Item item=new Catalog.Item();
    JSONObject source; @Before public void init()throws Exception{source=new JSONObject().put("url","https://catalog.example.org/api.php/provide/vod")
        .put("name","示例").put("type","vod").put("official",true).put("headers","private");

        item.source=source.getString("url");item.title="示例剧 · 第1集";item.vodId="123";item.year="2025";
        item.url="https://media.example.org/video/01.m3u8";
        from.put("sources",new JSONArray().put(source));
    }
    JSONObject send()throws Exception{return SyncData.send(from,true,true,true,Collections.emptyList());}
    @Test public void dryRunAndReplay()throws Exception{
        from.remember(item,12345,50000,false);from.toggleFavorite(item);
        JSONObject packet=send();
        assertFalse(packet.toString().contains("catalog.example"));
        assertEquals(1,SyncData.merge(to,packet,false).progress);
        assertEquals(0,to.position(item.url));assertFalse(to.favorite(item));
        SyncData.merge(to,packet,true);assertEquals(12345,to.resumePosition(item));assertTrue(to.favorite(item));
        SyncData repeat=SyncData.merge(to,packet,true);assertEquals(0,repeat.favorites+repeat.progress);
    }
    @Test public void conflictAndFinished()throws Exception{
        from.remember(item,0,50000,true);JSONObject packet=send();
        item.url="https://backup.example.org/video/01.m3u8";to.remember(item,14000,50000,false);
        JSONObject row=packet.getJSONArray("history").getJSONObject(0);
        row.put("watchedAt",1);assertEquals(0,SyncData.merge(to,packet,true).progress);assertEquals(14000,to.resumePosition(item));
        row.put("watchedAt",System.currentTimeMillis()+1000);assertEquals(1,SyncData.merge(to,packet,true).progress);
        assertEquals(0,to.resumePosition(item));assertEquals(1,to.array("history").length());
        assertTrue(to.array("history").getJSONObject(0).getBoolean("finished"));
    }
    @Test public void sourceOptInAndLocalShelf()throws Exception{
        item.url="";from.toggleFavorite(item);
        assertEquals(0,SyncData.merge(to,send(),true).favorites);
        JSONObject packet=SyncData.send(from,true,false,false,Collections.singletonList(source));
        assertFalse(packet.toString().contains("private"));assertFalse(packet.toString().contains("official"));
        assertEquals(1,SyncData.merge(to,packet,true).favorites);assertTrue(to.favorite(item));
        assertFalse(to.array("sources").getJSONObject(0).getBoolean("enabled"));
        to.put("favorites",new JSONArray().put(item.json().put("shelf",3)));
        SyncData.merge(to,packet,true);assertEquals(3,to.array("favorites").getJSONObject(0).getInt("shelf"));
        assertEquals(1,to.array("sources").length());
    }
    @Test public void settingsPrivacy()throws Exception{
        from.putObject("preferences",new JSONObject().put("accent",3).put("speed",1.5).put("theme",7).put("switch",false).put("secret","private"));
        from.remember(item,1000);from.searchHistory("private");
        to.putObject("preferences",new JSONObject().put("incognito",true).put("theme",1));
        JSONObject packet=send();assertFalse(packet.toString().contains("private"));
        packet.getJSONObject("preferences").put("incognito",false);
        SyncData r=SyncData.merge(to,packet,true);assertEquals(3,r.prefs);assertEquals(0,r.progress);
        JSONObject prefs=to.object("preferences");assertTrue(prefs.getBoolean("incognito"));
        assertEquals(1,prefs.getInt("theme"));assertEquals(3,prefs.getInt("accent"));assertFalse(prefs.getBoolean("switch"));
    }
    @Test public void excludeCredentials()throws Exception{
        for(String u:new String[]{"http://127.0.0.1/a",new java.net.URI("https","user:pass","example.org",-1,"/x",null,null).toString(),"https://example.org/key/abcdef",
            "https://example.org/v?token=123","file:///data/video","https://abc.local/a","https://example.org/path#token"}){
            assertFalse(SyncData.publicUrl(u));
        }
        item.headers.put("Cookie","private");from.remember(item,1000);from.toggleFavorite(item);
        assertEquals(2,send().getInt("skipped"));
    }
    @Test public void noEvictionOrPartialWrite()throws Exception{
        from.remember(item,1000);from.toggleFavorite(item);
        for(int i=0;i<60;i++){item.url="https://example.org/"+i;item.title="其他 · 第"+i+"集";to.remember(item,i);}
        assertEquals(0,SyncData.merge(to,send(),false).progress);
        JSONObject packet=send();packet.getJSONArray("history").put("invalid");
        assertThrows(JSONException.class,()->SyncData.merge(to,packet,true));
        assertEquals(0,to.array("favorites").length());assertEquals(60,to.array("history").length());
    }
}
