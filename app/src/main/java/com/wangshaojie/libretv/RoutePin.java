package com.wangshaojie.libretv;

import java.util.List;
import org.json.JSONObject;

/** Local-only preference. Do not persist stream links or credentials. */
final class RoutePin {
    private static final String DATA="pinnedVodRoutes";
    private static String key(Catalog.Item i){
        if(i.live||i.source.isEmpty()||i.vodId.isEmpty())return "";
        try{return Pairing.hash(i.source+"\n"+i.vodId);}
        catch(Exception ignored){return "";}
    }
    static String line(Store store,Catalog.Item i){
        String id=key(i);
        return id.isEmpty()?"":store.object(DATA).optString(id);
    }
    static boolean save(Store store,Catalog.Item i,boolean lock){
        String id=key(i);
        if(id.isEmpty()||lock&&i.line.isEmpty())return false;
        JSONObject pins=store.object(DATA);
        try{
            if(lock)pins.put(id,i.line);else pins.remove(id);
            store.putObject(DATA,pins);return true;
        }catch(org.json.JSONException ignored){return false;}
    }
    static Catalog.Item preferred(Store store,List<Catalog.Item> options,Catalog.Item current){
        if(!line(store,current).isEmpty())return current;
        for(Catalog.Item i:options)if(!line(store,i).isEmpty())return i;
        return null;
    }
}
