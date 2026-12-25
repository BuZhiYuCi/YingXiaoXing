package com.wangshaojie.libretv;

import android.content.SharedPreferences;
import java.net.URI;
import java.util.*;
import org.json.*;

/** Selective exchange, never a restore. Unselected source addresses stay local. */
final class SyncData {
    static boolean publicUrl(String url){
        try{
            URI u=new URI(url);
            return url.length()<1024 && Catalog.httpUrl(url,null)!=null && u.getUserInfo()==null
                && u.getRawQuery()==null && u.getFragment()==null && u.getHost()!=null
                && u.getHost().matches("(?i)[a-z0-9.-]+\\.[a-z]{2,}")
                && !u.getHost().matches("(?i).*\\.(local|lan|internal|localhost|home|arpa)")
                && u.getRawPath().matches("[a-zA-Z0-9/_.-]*")
                && !u.getRawPath().matches("(?i).*(token|secret|auth|password|apikey|/key/|/get\\.php|/live/[^/]+/[^/]+/).*");
        }catch(Exception e){return false;}
    }
    static boolean eligible(JSONObject j){
        return j!=null && j.optString("type").matches("live|vod") && publicUrl(j.optString("url"))
            && !j.optString("name").trim().isEmpty() && j.optString("name").length()<=100;
    }
    static JSONObject settings(JSONObject p)throws JSONException{
        JSONObject out=new JSONObject();
        String[] keys={"theme","accent","ratio","speed","intro","outro","holdRate","step","holdLeft","holdRight"};
        double[] min={0,0,0,0.25,0,0,2,1,2,2}, max={2,5,2,4,600,600,5,120,5,5};
        for(int i=0;i<keys.length;i++){
            double v=p.optDouble(keys[i],-1);
            if(v>=min[i]&&v<=max[i]&&(i==3||v==(int)v))out.put(keys[i],v);
        }
        for(String k:new String[]{"continuous","switch","smartRoute","autoStall","warmNext","filter"})
            if(p.opt(k) instanceof Boolean)out.put(k,p.getBoolean(k));
        return out;
    }
    private static JSONObject source(JSONObject j)throws JSONException{
        return new JSONObject().put("type",j.getString("type")).put("name",j.getString("name"))
            .put("url",j.getString("url")).put("enabled",false);
    }
    static JSONObject send(Store store,boolean fav,boolean progress,boolean prefs,List<JSONObject> chosen)throws Exception{
        JSONObject data=new JSONObject().put("version",1);
        JSONArray sources=new JSONArray();
        for(JSONObject j:chosen)if(eligible(j))sources.put(source(j));
        data.put("sources",sources);
        if(chosen.size()>300)throw new JSONException("size");
        if(prefs)data.put("preferences",settings(store.object("preferences")));
        int skipped=0;
        for(String k:new String[]{"favorites","history"}){
            boolean history=k.equals("history");
            if(history?!progress:!fav)continue;
            JSONArray arr=store.array(k),out=new JSONArray();
            for(int n=0;n<arr.length();n++){
                JSONObject j=arr.optJSONObject(n);
                if(j==null)continue;
                Catalog.Item it=Catalog.Item.from(j);
                if(it.live || !it.headers.isEmpty() || (!it.url.isEmpty()&&!publicUrl(it.url))
                    || (it.url.isEmpty()&&(history||!publicUrl(it.source)||it.vodId.isEmpty()))
                    || (history&&j.optLong("watchedAt")<=0)){skipped++;continue;}
                JSONObject row=new JSONObject().put("title",it.title).put("year",it.year).put("url",it.url);
                if(publicUrl(it.source)&&it.vodId.matches("[a-zA-Z0-9_-]{1,64}"))
                    row.put("ref",Pairing.hash(it.source)).put("vodId",it.vodId);
                if(history)row.put("watchedAt",j.optLong("watchedAt")).put("position",store.position(it.url))
                    .put("duration",j.optLong("duration")).put("finished",j.optBoolean("finished"));
                else row.put("shelf",j.optInt("shelf"));
                out.put(row);
            }
            if(out.length()>5000)throw new JSONException("size");
            data.put(k,out);
        }
        return data.put("skipped",skipped);
    }
    static String counts(JSONObject data){
        JSONObject p=data.optJSONObject("preferences");
        return "收藏 "+size(data,"favorites")+"  ·  进度 "+size(data,"history")+"  ·  设置 "+
            (p==null?0:p.length())+"  ·  片源 "+size(data,"sources");
    }
    static int size(JSONObject j,String key){return j.optJSONArray(key)==null?0:j.optJSONArray(key).length();}

    int favorites,progress,prefs,sources,skipped;
    String details="";
    String summary(){
        return "新增收藏 "+favorites+" 条，更新进度 "+progress+" 条\n应用偏好 "+prefs+" 项，新增片源 "+sources+" 个\n保留本机或跳过 "+skipped+" 条";
    }
    // Preview and commit run against fresh local data on the main thread.
    static SyncData merge(Store store,JSONObject data,boolean apply)throws Exception{
        if(size(data,"history")>60||size(data,"sources")>300||size(data,"favorites")>5000)throw new JSONException("size");
        if(data.getInt("version")!=1)throw new JSONException("version");
        SyncData r=new SyncData();
        SharedPreferences.Editor edit=store.syncEditor();
        JSONArray src=store.array("sources");
        Map<String,JSONObject> refs=new HashMap<>();
        for(int i=0;i<src.length();i++){
            JSONObject j=src.optJSONObject(i);
            if(j!=null&&publicUrl(j.optString("url")))refs.put(Pairing.hash(j.getString("url")),j);
        }
        for(int i=0;i<size(data,"sources");i++){
            JSONObject j=data.getJSONArray("sources").getJSONObject(i);
            if(!eligible(j)||refs.containsKey(Pairing.hash(j.getString("url")))){r.skipped++;continue;}
            JSONObject s=source(j);
            refs.put(Pairing.hash(s.getString("url")),s);src.put(s);r.sources++;
            r.details+="\n"+s.getString("name")+" · "+s.getString("url");
        }
        if(r.sources>0)edit.putString("sources",src.toString());
        JSONObject local=store.object("preferences");
        if(data.optJSONObject("preferences")!=null){
            JSONObject p=settings(data.getJSONObject("preferences"));
            for(Iterator<String> keys=p.keys();keys.hasNext();){
                String k=keys.next();local.put(k,p.get(k));r.prefs++;
            }
            if(r.prefs>0)edit.putString("preferences",local.toString());
        }
        for(String key:new String[]{"favorites","history"}){
            boolean history=key.equals("history");
            if(size(data,key)==0)continue;
            JSONArray rows=store.array(key);
            List<JSONObject> all=new ArrayList<>();
            Set<String> ids=new HashSet<>();
            for(int i=0;i<rows.length();i++){
                JSONObject j=rows.getJSONObject(i);all.add(j);ids.add(Store.itemKey(Catalog.Item.from(j)));
            }
            for(int i=0;i<size(data,key);i++){
                JSONObject row=data.getJSONArray(key).getJSONObject(i);
                Catalog.Item it=new Catalog.Item();
                it.title=row.optString("title");it.url=row.optString("url");it.year=row.optString("year");
                JSONObject ref=refs.get(row.optString("ref"));
                if(ref!=null&&"vod".equals(ref.optString("type"))&&row.optString("vodId").matches("[a-zA-Z0-9_-]{1,64}")){
                    it.source=ref.getString("url");it.sourceName=ref.optString("name");it.vodId=row.getString("vodId");
                }
                if(it.title.isEmpty()||it.title.length()>512||(!it.url.isEmpty()&&!publicUrl(it.url))
                    || (it.url.isEmpty()&&(history||it.source.isEmpty()))){r.skipped++;continue;}
                if(!history){
                    if(!ids.add(Store.itemKey(it))){r.skipped++;continue;}
                    int shelf=row.optInt("shelf");
                    all.add(it.json().put("shelf",shelf>=1&&shelf<=3?shelf:0));r.favorites++;continue;
                }
                long when=row.optLong("watchedAt"),pos=row.optLong("position"),duration=row.optLong("duration");
                if(local.optBoolean("incognito")||when<=0||when>System.currentTimeMillis()+300000
                    ||pos<0||duration<0||pos>604800000L||duration>604800000L){r.skipped++;continue;}
                JSONObject old=null;
                for(JSONObject j:all)if(Rules.sameEpisode(it,Catalog.Item.from(j))&&(old==null||j.optLong("watchedAt")>old.optLong("watchedAt")))old=j;
                if(old==null&&all.size()>=60||old!=null&&(old.optLong("watchedAt")<=0||old.optLong("watchedAt")>=when)){r.skipped++;continue;}
                JSONObject entry=old==null?it.json():old;
                if(old==null)all.add(entry);
                boolean done=row.optBoolean("finished");
                entry.put("watchedAt",when).put("duration",duration).put("finished",done);
                edit.putLong("position:"+entry.getString("url"),done?0:pos);r.progress++;
            }
            if(history)Collections.sort(all,(a,b)->Long.compare(b.optLong("watchedAt"),a.optLong("watchedAt")));
            if(history?r.progress>0:r.favorites>0)edit.putString(key,new JSONArray(all).toString());
        }
        if(apply)edit.apply();
        return r;
    }
}
