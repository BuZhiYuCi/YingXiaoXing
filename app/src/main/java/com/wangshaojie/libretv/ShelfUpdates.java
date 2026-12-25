package com.wangshaojie.libretv;

import java.util.*;
import org.json.*;

/** Network work runs off the UI thread. Apply only to matching, still-current favorites on main. */
@androidx.media3.common.util.UnstableApi
final class ShelfUpdates {
    static final long PERIOD=4*3600000L;
    static boolean enabled(Store store){
        JSONObject prefs=store.object("preferences");
        return prefs.optBoolean("shelfAuto",true)&&!prefs.optBoolean("incognito");
    }
    private static Set<String> sources(Store store){
        Set<String> allowed=new HashSet<>();
        JSONArray list=store.array("sources");
        for(int n=0;n<list.length();n++){
            JSONObject entry=list.optJSONObject(n);
            if(entry!=null&&"vod".equals(entry.optString("type"))&&entry.optBoolean("enabled",true))
                allowed.add(entry.optString("url"));
        }
        return allowed;
    }
    static List<Catalog.Item> pending(Store store,boolean manual,long now){
        List<Catalog.Item> queue=new ArrayList<>();
        if(!manual&&!enabled(store))return queue;
        Library library=new Library(store);
        Set<String> allowed=sources(store);
        for(JSONObject meta:library.saved.values()){
            Catalog.Item it=Catalog.Item.from(meta);
            if(it.live||it.source.isEmpty()||it.vodId.isEmpty()||!allowed.contains(it.source)||library.state(it)==3)continue;
            long last=meta.optLong("checkedAt");
            if(manual||last<=0||last>now||now-last>=PERIOD)queue.add(it);
        }
        return queue;
    }
    static boolean eligible(Store store,Catalog.Item item){
        if(!sources(store).contains(item.source))return false;
        JSONArray list=store.array("favorites");
        for(int n=0;n<list.length();n++){
            JSONObject row=list.optJSONObject(n);
            if(row==null||!item.vodId.equals(row.optString("vodId"))||!item.source.equals(row.optString("source")))continue;
            Catalog.Item current=Catalog.Item.from(row);
            if(Store.itemKey(current).equals(Store.itemKey(item)))
                return !current.live&&row.optInt("shelf")!=3&&Library.key(current).equals(Library.key(item));
        }
        return false;
    }
    static String fetch(Catalog.Item item,Probe.Session session){
        try{
            String address=MainActivity.cmsUrl(item.source,"videolist","ids",item.vodId);
            String data=session.text(address);
            return Library.latest(item,Catalog.episodes(data,item.source,item.sourceName).values());
        }catch(Exception unavailable){return "";}
    }
    static boolean apply(Store store,Catalog.Item item,String latest,long started,boolean manual){
        if(latest.isEmpty()||!manual&&!enabled(store)||!sources(store).contains(item.source))return false;
        JSONObject row=new Library(store).saved.get(Store.itemKey(item));
        if(row==null||row.optInt("shelf")==3)return false;
        Catalog.Item current=Catalog.Item.from(row);
        if(!Library.key(current).equals(Library.key(item))||current.live)return false;
        long now=System.currentTimeMillis(),checked=row.optLong("checkedAt");
        if(checked>started&&checked<=now)return false;
        if(Library.count(latest)<Library.count(row.optString("latest")))return false;
        return Library.patch(store,current,0,latest,now);
    }
}
