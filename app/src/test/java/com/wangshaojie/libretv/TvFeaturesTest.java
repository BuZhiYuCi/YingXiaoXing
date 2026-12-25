package com.wangshaojie.libretv;

import org.json.*;
import org.junit.*;
import static org.junit.Assert.*;
import java.util.*;
import java.time.Instant;

public class TvFeaturesTest {
    final String base="https://example.org/tv/list.m3u";
    List<Catalog.Item> sample(){
        return Television.parse("#EXTM3U\n#EXTINF:-1 tvg-id=\"c1\" tvg-logo=\"1.png\",CCTV1\n1.m3u8\n"+
            "#EXTINF:-1,CCTV-1高清\n#EXTVLCOPT:http-user-agent=TV\n2.m3u8\n#EXTINF:-1,湖南卫视\n3.m3u8\n"+
            "#EXTINF:-1,湖北广播电视台新闻综合频道\n4.m3u8\n#EXTINF:-1,电影轮播\n5.m3u8\n",base);
    }
    @Test public void groupsAndIcons(){
        List<Catalog.Item> s=sample();assertEquals(4,s.size());
        assertEquals("央视",s.get(0).group);assertEquals("卫视",s.get(2).group);assertEquals("地方台",s.get(3).group);
        assertEquals("湖北新闻综合",s.get(3).title);assertEquals("https://example.org/tv/1.png",s.get(0).poster);
        assertEquals("c1",Catalog.Item.from(s.get(0).json()).tvId);assertTrue(s.get(1).poster.isEmpty());
        assertNotEquals(Television.canonical("CCTV5"),Television.canonical("CCTV5+"));
        assertNotEquals(Television.canonical("CCTV4欧洲"),Television.canonical("CCTV4"));
    }
    @Test public void routesAndHistory()throws Exception{
        List<Catalog.Item> s=sample();
        List<Catalog.Item> merged=Television.merge(Arrays.asList(s,s),new JSONObject());
        assertEquals(3,merged.size());assertEquals(1,merged.get(0).tvRoutes.size());
        assertFalse(merged.get(0).json().has("tvRoutes"));
        Catalog.Item parsed=TvRoute.read(merged.get(0).json().put("tvRoutes",new JSONArray().put(s.get(1).json()).put(s.get(2).json())));
        TvRoute r=new TvRoute();r.select(parsed);assertFalse(r.stalled(true,100));assertTrue(r.stalled(true,15100));
        assertTrue(r.next());assertEquals("TV",r.current().headers.get("User-Agent"));
        r.select(parsed);assertFalse(r.next());assertFalse(r.stalled(false,20000));
        r.select(merged.get(1));assertEquals("湖南卫视",r.current().title);assertFalse(r.next());
        assertEquals(Arrays.asList(merged.get(1),merged.get(0)),Television.recent(merged,Arrays.asList(s.get(2),s.get(1),s.get(0))));
        JSONObject health=new JSONObject().put(s.get(0).url,new JSONObject().put("ok",false));
        assertEquals(s.get(1).url,Television.merge(Collections.singletonList(s),health).get(0).url);
    }
    @Test public void gesturesAndLatency(){
        assertEquals(1,Television.swipe(8,-150,2));assertEquals(-1,Television.swipe(0,200,2));
        assertEquals(0,Television.swipe(88,90,1));assertEquals(0,Television.swipe(1,40,1));
        assertEquals("",Television.delay(Long.MIN_VALUE+1));assertTrue(Television.delay(5810).contains("6 秒"));
    }
    @Test public void timezoneAndBoundaries()throws Exception{
        String xml="<!DOCTYPE tv SYSTEM \"xmltv.dtd\"><tv><channel id=\"c1\"><display-name>央视1</display-name><icon src=\"/logo.png\"/></channel>"+
            "<programme start=\"20260101093000 +0800\" stop=\"20260101100000 +0800\" channel=\"c1\"><title>早间</title></programme>"+
            "<programme start=\"202601010200 +0000\" stop=\"202601010300 +0000\" channel=\"c1\"><title>新闻</title></programme></tv>";
        TvGuide g=TvGuide.parse(xml,base);
        long edge=Instant.parse("2026-01-01T02:00:00Z").toEpochMilli();
        Catalog.Item item=sample().get(0);
        assertEquals("https://example.org/logo.png",g.logo(item));
        assertTrue(g.info(item,edge-1).contains("早间\n下一档"));item.tvId="";
        assertEquals("正在播  新闻",g.info(item,edge));assertEquals("",g.info(item,edge+3600000));
        assertEquals("",g.info(sample().get(2),edge));
    }
    private byte[] gzip(byte[] data)throws Exception{
        java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
        try(java.util.zip.GZIPOutputStream gz=new java.util.zip.GZIPOutputStream(out)){gz.write(data);}
        return out.toByteArray();
    }
    @Test public void compressedGuideFallback()throws Exception{
        String xml="<tv><channel id='old'><display-name>湖南卫视</display-name></channel>"+
            "<channel id='new'><display-name>湖南卫视</display-name><icon src=''/></channel>"+
            "<programme channel='new' start='20260101020000 +0000' stop='20260101030000 +0000'><title>新闻</title></programme></tv>";
        TvGuide g=TvGuide.read(gzip(xml.getBytes("UTF-8")),base);
        Catalog.Item item=sample().get(2);
        assertTrue(g.logo(item)==null||g.logo(item).isEmpty());
        assertEquals("正在播  新闻",g.info(item,Instant.parse("2026-01-01T02:30:00Z").toEpochMilli()));
    }
    @Test public void rejectBrokenAndOversizedGzip()throws Exception{
        assertThrows(java.io.IOException.class,()->TvGuide.read(new byte[]{31,-117,0},base));
        byte[] large=gzip(new byte[12*1024*1024+1]);
        assertThrows(java.io.IOException.class,()->TvGuide.read(large,base));
    }
    @Test public void guideFollowsTimeZoneChanges()throws Exception{
        TimeZone saved=TimeZone.getDefault();
        try{
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
            TvGuide guide=TvGuide.parse("<tv><programme channel='c1' start='20260101233000 +0000' stop='20260102003000 +0000'><title>跨日</title></programme></tv>",base);
            long now=Instant.parse("2026-01-01T15:30:00Z").toEpochMilli();
            assertTrue(guide.info(sample().get(0),now).contains("23:30"));
            TimeZone.setDefault(TimeZone.getTimeZone("GMT+08:00"));
            assertTrue(guide.info(sample().get(0),now).contains("01/02 07:30"));
        }finally{TimeZone.setDefault(saved);}
    }
    @Test public void invalidGuide(){
        assertThrows(Exception.class,()->TvGuide.parse("<tv/>",base));
        assertThrows(Exception.class,()->TvGuide.parse("<!DOCTYPE tv [<!ENTITY x 'bad'>]><tv/>",base));
    }
}
