package com.wangshaojie.libretv;

import java.util.*;
import org.json.*;

/** A derived view of existing records. Opening a shelf never rewrites old history. */
final class Library {
    static final String[] TABS={"全部","正在追","想看","已看完","有新集"};
    final Map<String,List<Catalog.Item>> groups=new LinkedHashMap<>();
    final Map<String,JSONObject> details=new HashMap<>();
    final Map<String,JSONObject> saved=new LinkedHashMap<>();
    private final Store store;

    static Library historyOnly(Store store){return new Library(store,false);}
    Library(Store store){this(store,true);}
    private Library(Store store,boolean includeShelf){
        this.store=store;
        JSONArray history=store.array("history"),favorites=includeShelf?store.array("favorites"):new JSONArray();
        for(int n=0;n<history.length();n++){
            JSONObject j=history.optJSONObject(n);if(j==null)continue;
            Catalog.Item it=Catalog.Item.from(j);
            details.put(it.url,j);
            String key=key(it);
            if(!groups.containsKey(key))groups.put(key,new ArrayList<>());
            groups.get(key).add(it);
        }
        for(int n=0;n<favorites.length();n++){
            JSONObject j=favorites.optJSONObject(n);
            if(j!=null)saved.put(Store.itemKey(Catalog.Item.from(j)),j);
        }
    }
    static String key(Catalog.Item it){
        if(it.live)return "live:"+it.url;
        String name=Catalog.titleKey(Catalog.seriesTitle(it));
        if(!it.source.isEmpty()&&!it.vodId.isEmpty())
            return new JSONArray(Arrays.asList(name,it.year,it.source,it.vodId)).toString();
        if(!name.isEmpty()&&!it.year.isEmpty()&&!Catalog.episodeTitle(it).isEmpty())
            return new JSONArray(Arrays.asList(name,it.year,it.source,it.category)).toString();
        return "item:"+Store.itemKey(it);
    }
    List<Catalog.Item> heads(){
        List<Catalog.Item> result=new ArrayList<>();
        for(List<Catalog.Item> group:groups.values())result.add(group.get(0));
        return result;
    }
    int state(Catalog.Item it){
        JSONObject j=saved.get(Store.itemKey(it));
        int value=j==null?0:j.optInt("shelf");
        return value>=1&&value<=3?value:groups.containsKey(key(it))?1:2;
    }
    static boolean patch(Store store,Catalog.Item it,int state,String latest,long time){
        JSONArray a=store.array("favorites");
        for(int i=0;i<a.length();i++){
            JSONObject entry=a.optJSONObject(i);
            if(entry==null||!Store.itemKey(it).equals(Store.itemKey(Catalog.Item.from(entry))))continue;
            try{
                if(state>=1&&state<=3)entry.put("shelf",state);
                if(latest!=null)entry.put("latest",latest).put("checkedAt",time);
            }catch(JSONException bad){return false;}
            store.put("favorites",a);return true;
        }
        return false;
    }
    static String latest(Catalog.Item favorite,Collection<List<Catalog.Item>> routes){
        int max=-1;
        for(List<Catalog.Item> route:routes)for(Catalog.Item ep:route){
            if(!Catalog.titleKey(Catalog.seriesTitle(ep)).equals(Catalog.titleKey(Catalog.seriesTitle(favorite))))continue;
            if(!favorite.year.isEmpty()&&!ep.year.isEmpty()&&!favorite.year.equals(ep.year))continue;
            if(!favorite.vodId.equals(ep.vodId))continue;
            max=Math.max(max,Rules.number(ep));
        }
        return max<0?"":"更新至 "+max+" 集";
    }
    static int count(String label){
        if(!label.matches("更新至 [0-9]{1,5} 集"))return -1;
        return Integer.parseInt(label.substring(4,label.length()-2));
    }
    boolean behind(Catalog.Item item){
        if(item.live||state(item)!=1)return false;
        JSONObject row=saved.get(Store.itemKey(item));
        int latest=row==null?-1:count(row.optString("latest"));
        if(latest<1)return false;
        List<Catalog.Item> watched=groups.get(key(item));
        if(watched==null)return false;
        int highest=-1;
        for(Catalog.Item ep:watched)highest=Math.max(highest,Rules.number(ep));
        return highest>=0&&latest>highest;
    }
    String shelfText(Catalog.Item item){
        JSONObject j=saved.get(Store.itemKey(item));
        List<Catalog.Item> group=groups.get(key(item));
        String label=TABS[state(item)];
        if(item.live)return label+"\n电视直播";
        if(group!=null){
            String ep=Catalog.episodeTitle(group.get(0));
            if(!ep.isEmpty())label+=" · 看到"+ep;
        }
        String latest=j==null?"":j.optString("latest");
        return label+"\n"+(!latest.isEmpty()?latest:!item.remarks.isEmpty()?item.remarks:"暂无更新信息");
    }
    static String time(long ms){
        long s=ms/1000;
        return String.format(Locale.ROOT,"%02d:%02d",s/60,s%60);
    }
    String historyText(Catalog.Item it,boolean longFormat){
        JSONObject j=details.get(it.url);
        String ep=Catalog.episodeTitle(it);
        long at=j.optLong("watchedAt"),position=store.position(it.url);
        String line=it.live?"直播":j.optBoolean("finished")?"已看完":time(position);
        if(longFormat&&!it.live&&j.optLong("duration")>0)line+=" / "+time(j.optLong("duration"));
        if(!ep.isEmpty())line=ep+" · "+line;
        if(at>0)line+=(longFormat?"   ":"\n")+new java.text.SimpleDateFormat(longFormat?"yyyy-MM-dd HH:mm":"MM-dd HH:mm",Locale.getDefault()).format(new Date(at));
        return line;
    }
    int percent(Catalog.Item it){
        JSONObject j=details.get(it.url);
        if(j.optBoolean("finished"))return 100;
        long duration=j.optLong("duration");
        return duration<=0?-1:(int)Math.min(100,100.0*store.position(it.url)/duration);
    }
}
