package com.wangshaojie.libretv;

import org.json.JSONObject;
import java.util.List;

/** 影小星：与界面无关的边界检查。 */
final class Rules {
    static int seconds(JSONObject p,String key){
        int n=p.optInt(key);
        return n>=0&&n<=600?n:0;
    }
    static boolean backup(JSONObject j){
        if((j.has("searches")&&j.optJSONArray("searches")==null)||j.optInt("version")!=1||j.optJSONArray("sources")==null||
           j.optJSONArray("favorites")==null||j.optJSONArray("history")==null||
           j.optJSONObject("positions")==null||j.optJSONObject("preferences")==null)return false;
        for(String key:new String[]{"sources","favorites","history"}){
            org.json.JSONArray a=j.optJSONArray(key);
            for(int n=0;n<a.length();n++){
                JSONObject v=a.optJSONObject(n);
                if(v==null)return false;
                if(key.equals("sources")){
                    if(Catalog.httpUrl(v.optString("url"),null)==null)return false;
                }else if(v.optString("title").trim().isEmpty())return false;
            }
        }
        return true;
    }
    static int skip(long duration,long pos,int intro,int outro,boolean fresh){
        if(pos<0||duration<=(intro+outro)*1000L+30000L)return 0;
        if(fresh&&intro>0&&pos<intro*1000L)return 1;
        return outro>0&&pos>=duration-outro*1000L?2:0;
    }
    static boolean sameEpisode(Catalog.Item a,Catalog.Item b){
        if(a.live||b.live)return false;
        if(!a.url.isEmpty()&&a.url.equals(b.url))return true;
        if(!a.year.equals(b.year)||Catalog.episodeTitle(a).isEmpty())return false;
        if(a.year.isEmpty()&&(a.source.isEmpty()||a.vodId.isEmpty()||!a.source.equals(b.source)||!a.vodId.equals(b.vodId)))return false;
        if(!a.source.isEmpty()&&a.source.equals(b.source)&&!a.vodId.isEmpty()&&!b.vodId.isEmpty()&&!a.vodId.equals(b.vodId))return false;
        return Catalog.titleKey(Catalog.seriesTitle(a)).equals(Catalog.titleKey(Catalog.seriesTitle(b)))
            &&Catalog.titleKey(Catalog.episodeTitle(a)).equals(Catalog.titleKey(Catalog.episodeTitle(b)));
    }
    static int number(Catalog.Item item){
        String label=Catalog.episodeTitle(item).trim();
        java.util.regex.Matcher match=java.util.regex.Pattern.compile("(?i)^(?:第|E|EP)? *([0-9]{1,5}) *(?:集|话|期)?$").matcher(label);
        return match.matches()?Integer.parseInt(match.group(1)):-1;
    }
    static long resumePoint(long pos,long duration){
        return duration>0&&duration-pos<=Math.min(90000L,duration/20)?0:pos;
    }
    static int matching(Catalog.Item from,List<Catalog.Item> list){
        String episode=Catalog.titleKey(Catalog.episodeTitle(from));
        if(episode.isEmpty())return -1;
        for(int n=0;n<list.size();n++){
            Catalog.Item to=list.get(n);
            if(from.url.equals(to.url)||!from.year.isEmpty()&&!to.year.isEmpty()&&!from.year.equals(to.year))continue;
            if(Catalog.titleKey(Catalog.seriesTitle(from)).equals(Catalog.titleKey(Catalog.seriesTitle(to)))
                &&episode.equals(Catalog.titleKey(Catalog.episodeTitle(to))))return n;
        }
        return -1;
    }
    // 只处理结束的、未加密且使用显式 CUE-OUT/CUE-IN 对的简单 VOD。
    static String clean(String text){
        if(!text.contains("#EXT-X-CUE-OUT")||!text.contains("#EXT-X-ENDLIST")
            ||text.contains("#EXT-X-KEY")||text.contains("#EXT-X-MAP")||text.contains("#EXT-X-BYTERANGE")
            ||text.contains("#EXT-X-STREAM-INF")||text.contains("#EXT-X-PART:"))return text;
        boolean in=false,pending=false;
        int removed=0,kept=0,block=0;
        StringBuilder out=new StringBuilder();
        for(String s:text.split("\\r?\\n")){
            String tag=s.trim();
            if(tag.equals("#EXT-X-CUE-OUT")||tag.startsWith("#EXT-X-CUE-OUT:")){
                if(in||pending)return text;
                in=true;block=0;continue;
            }
            if(tag.equals("#EXT-X-CUE-IN")){
                if(!in||pending||block==0)return text;
                in=false;out.append("#EXT-X-DISCONTINUITY\n");continue;
            }
            if(tag.startsWith("#EXTINF:")){if(pending)return text;pending=true;}
            if(!tag.isEmpty()&&!tag.startsWith("#")){
                if(!pending)return text;
                pending=false;
                if(in){block++;removed++;}else kept++;
            }
            if(!in)out.append(s).append('\n');
        }
        return in||pending||removed==0||kept==0?text:out.toString();
    }
}
