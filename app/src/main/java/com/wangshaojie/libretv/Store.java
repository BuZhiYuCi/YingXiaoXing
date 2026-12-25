package com.wangshaojie.libretv;
import android.content.*;
import org.json.*;
import java.util.*;
import java.io.*;

public final class Store {
    private final SharedPreferences prefs;
    final android.content.res.AssetManager assets;
    SharedPreferences.Editor syncEditor(){return prefs.edit();}
    public Store(Context context){
        this(context.getSharedPreferences("libretv",Context.MODE_PRIVATE),context);
    }
    /**
     * 直接给定 SharedPreferences 的构造入口。
     *
     * 只给单元测试用：单测跑在 JVM 上，没有真实的 Android Context，
     * 传一个内存实现就能验证删除/清空这类纯数据逻辑。
     * 测试路径没有 assets，preset 迁移因此跳过 —— 它只影响内置源清单，与记录无关。
     */
    Store(SharedPreferences prefs){
        this(prefs,null);
    }
    private Store(SharedPreferences prefs,Context context){
        this.prefs=prefs;assets=context==null?null:context.getAssets();
        // context 为 null 表示走的是单测路径：没有 assets，跳过内置源迁移
        if(context==null)return;
        // Source-free editions never rewrite older or manually imported sources.
        final JSONArray defaults;
        try{defaults=asset(context,"default-sources.json");}
        catch(Exception ex){android.util.Log.w("YingXiaoXing","Cannot load local presets");return;}
        if(defaults.length()==0)return;
        if(prefs.getBoolean("presets-sg3",false)){
            if(!prefs.getBoolean("tv-preset-170",false))try{
                JSONArray list=array("sources");
                Set<String> existing=new HashSet<>(OfficialSources.readDismissed(this));
                for(int n=0;n<list.length();n++)if(list.optJSONObject(n)!=null)existing.add(sourceKey(list.optJSONObject(n)));
                for(int n=0;n<defaults.length();n++){
                    JSONObject s=defaults.getJSONObject(n);
                    if("live".equals(s.optString("type"))&&Television.extra(s.optString("url"))&&existing.add(sourceKey(s)))
                        list.put(s.put("official",true));
                }
                prefs.edit().putString("sources",list.toString()).putBoolean("tv-preset-170",true).apply();
            }catch(Exception ignored){}
            return;
        }
        try{
            JSONArray preset=defaults;
            JSONArray legacy=asset(context,"sg2-preset-keys.json");
            JSONArray migrated=migrateSources(array("sources"),preset,legacy,OfficialSources.readDismissed(this));
            SharedPreferences.Editor e=prefs.edit().putString("sources",migrated.toString())
                    .putBoolean("presets-sg3",true).putBoolean("tv-preset-170",true).remove("source-health").remove("channel-health");
            for(String k:prefs.getAll().keySet())if(k.startsWith("playlist:")||k.startsWith("discover:"))e.remove(k);
            e.apply();
        }catch(Exception ex){android.util.Log.w("VideoPlanet","Cannot load local presets");}
    }
    static JSONArray migrateSources(JSONArray previous,JSONArray preset,JSONArray legacy,Set<String> removed)throws JSONException{
        Set<String> seen=new HashSet<>(),old=new HashSet<>();
        for(int i=0;i<legacy.length();i++)old.add(legacy.optString(i));
        JSONArray out=new JSONArray();int active=0;
        for(int i=0;i<preset.length();i++){
            JSONObject s=new JSONObject(preset.getJSONObject(i).toString());
            String key=sourceKey(s);
            if(removed.contains(key)||!seen.add(key))continue;
            if("vod".equals(s.optString("type")))s.put("enabled",active++<5);
            out.put(s.put("official",true));
        }
        // 不删除用户自行添加的地址。迁移后先作为备选，以免悄悄启用额外片源。
        for(int i=0;i<previous.length();i++){
            JSONObject s=previous.optJSONObject(i);
            if(s==null||old.contains(sourceKey(s))||!seen.add(sourceKey(s)))continue;
            out.put(new JSONObject(s.toString()).put("enabled",false));
        }
        return out;
    }
    private static String sourceKey(JSONObject s){return s.optString("type")+":"+s.optString("url").replaceAll("/+$","");}
    private static JSONArray asset(Context context,String name)throws Exception{try(InputStream in=context.getAssets().open(name)){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return new JSONArray(out.toString("UTF-8"));}}
    public JSONArray array(String name){try{return new JSONArray(prefs.getString(name,"[]"));}catch(Exception e){return new JSONArray();}}
    public void put(String name,JSONArray data){prefs.edit().putString(name,data.toString()).apply();}
    public JSONObject object(String name){try{return new JSONObject(prefs.getString(name,"{}"));}catch(Exception e){return new JSONObject();}}
    public void putObject(String name,JSONObject data){prefs.edit().putString(name,data.toString()).apply();}
    public void remove(String name){prefs.edit().remove(name).apply();}
    private static int bucket(String key){
        if(key.startsWith("discover:"))return 1;
        if(key.startsWith("playlist:"))return 2;
        return key.equals("routeStats")?3:-1;
    }
    long[] cacheUsage(Context context){
        long[] result=new long[4];
        File[] files=new File(context.getCacheDir(),"posters").listFiles();
        if(files!=null)for(File file:files)if(file.isFile())result[0]+=file.length();
        for(Map.Entry<String,?> entry:prefs.getAll().entrySet()){
            int i=bucket(entry.getKey());
            if(i>0)result[i]+=String.valueOf(entry.getValue()).getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        }
        return result;
    }
    int removeFavorites(Set<String> selected){
        JSONArray old=array("favorites"),keep=new JSONArray();
        for(int i=0;i<old.length();i++){
            JSONObject j=old.optJSONObject(i);
            if(j==null||!selected.contains(itemKey(Catalog.Item.from(j))))keep.put(old.opt(i));
        }
        if(old.length()!=keep.length())put("favorites",keep);
        return old.length()-keep.length();
    }
    boolean clearAppCache(Context context){
        SharedPreferences.Editor changes=prefs.edit();
        for(String key:prefs.getAll().keySet()){
            if(bucket(key)>0)changes.remove(key);
        }
        boolean saved=changes.commit();
        return Images.clearPosters(context)&&saved;
    }
    public void cache(String key,List<Catalog.Item> items){JSONArray a=new JSONArray();for(Catalog.Item i:items)a.put(i.json());try{putObject(key,new JSONObject().put("time",System.currentTimeMillis()).put("items",a));}catch(Exception ignored){}}
    public List<Catalog.Item> cached(String key){List<Catalog.Item> out=new ArrayList<>();JSONArray a=object(key).optJSONArray("items");if(a!=null)for(int n=0;n<a.length();n++)if(a.optJSONObject(n)!=null)out.add(Catalog.Item.from(a.optJSONObject(n)));return out;}
    public void searchHistory(String term){if(object("preferences").optBoolean("incognito"))return;JSONArray next=new JSONArray().put(term),old=array("searches");for(int n=0;n<old.length()&&next.length()<12;n++)if(!term.equals(old.optString(n)))next.put(old.optString(n));put("searches",next);}
    /** 删掉一条搜索历史：命中的那一条移除，其余保持原顺序 */
    public boolean removeSearchHistory(String term){JSONArray old=array("searches"),next=new JSONArray();boolean removed=false;for(int n=0;n<old.length();n++){String value=old.optString(n);if(!removed&&value.equals(term)){removed=true;continue;}next.put(value);}if(removed)put("searches",next);return removed;}
    /** 清空搜索历史 */
    public void clearSearchHistory(){put("searches",new JSONArray());}
    public static String itemKey(Catalog.Item item){return item.url.isEmpty()?item.source+":"+item.vodId:item.url;}
    long resumePosition(Catalog.Item item){
        if(item.live)return 0;
        for(Catalog.Item recent:items("history"))if(Rules.sameEpisode(item,recent))return position(recent.url);
        return position(item.url);
    }
    public long position(String url){return prefs.getLong("position:"+url,0);}
    // 备份只包含用户数据，不复制缓存、崩溃日志或过期的测速结果。
    JSONObject backup()throws JSONException{
        return new JSONObject().put("version",1).put("sources",array("sources"))
            .put("favorites",array("favorites")).put("history",array("history"))
            .put("searches",array("searches")).put("positions",exportPositions())
            .put("preferences",object("preferences"));
    }
    boolean restore(JSONObject data){
        if(!Rules.backup(data))return false;
        SharedPreferences.Editor e=prefs.edit();
        for(String key:prefs.getAll().keySet()){
            if(key.startsWith("position:")||key.startsWith("discover:")||key.equals("source-health")||key.equals("routeStats"))e.remove(key);
        }
        for(String key:new String[]{"sources","favorites","history","preferences","searches"}){
            if(data.opt(key)!=null)e.putString(key,data.opt(key).toString());
        }
        JSONObject pos=data.optJSONObject("positions");
        for(Iterator<String> it=pos.keys();it.hasNext();){
            String url=it.next();
            if(Catalog.httpUrl(url,null)!=null)e.putLong("position:"+url,Math.max(0,pos.optLong(url)));
        }
        e.apply();return true;
    }
    public JSONObject exportPositions(){JSONObject out=new JSONObject();for(Catalog.Item item:items("history"))try{if(!item.url.isEmpty())out.put(item.url,position(item.url));}catch(Exception ignored){}return out;}
    public void importPositions(JSONObject data){if(data==null)return;SharedPreferences.Editor editor=prefs.edit();for(Iterator<String> keys=data.keys();keys.hasNext();){String url=keys.next();if(Catalog.httpUrl(url,null)!=null)editor.putLong("position:"+url,Math.max(0,data.optLong(url)));}editor.apply();}
    public void remember(Catalog.Item item,long position){remember(item,position,0,false);}
    void remember(Catalog.Item item,long position,long duration,boolean finished){
        if(object("preferences").optBoolean("incognito"))return;
        JSONArray previous=array("history"),next=new JSONArray();
        JSONObject entry=item.json();
        try{
            entry.put("watchedAt",System.currentTimeMillis());
            if(!item.live&&duration>0)entry.put("duration",duration);
            if(!item.live&&finished)entry.put("finished",true);
        }catch(JSONException e){return;}
        next.put(entry);
        for(int n=0;n<previous.length()&&next.length()<60;n++){
            JSONObject j=previous.optJSONObject(n);
            if(j!=null&&!j.optString("url").equals(item.url))next.put(j);
        }
        prefs.edit().putLong("position:"+item.url,item.live||finished?0:position)
            .putString("history",next.toString()).apply();
    }
    void deleteEpisodes(Set<String> urls){
        JSONArray old=array("history"),next=new JSONArray();
        SharedPreferences.Editor e=prefs.edit();
        for(int n=0;n<old.length();n++){
            JSONObject item=old.optJSONObject(n);if(item==null)continue;
            String url=item.optString("url");
            if(urls.contains(url))e.remove("position:"+url);else next.put(item);
        }
        e.putString("history",next.toString()).apply();
    }
    String favoritesSnapshot(){return prefs.getString("favorites","[]");}
    public boolean favorite(Catalog.Item item){JSONArray a=array("favorites");for(int n=0;n<a.length();n++)if(a.optJSONObject(n)!=null&&itemKey(Catalog.Item.from(a.optJSONObject(n))).equals(itemKey(item)))return true;return false;}
    public void toggleFavorite(Catalog.Item item){JSONArray a=array("favorites"),next=new JSONArray();boolean found=false;for(int n=0;n<a.length();n++){JSONObject j=a.optJSONObject(n);if(j==null)continue;if(itemKey(Catalog.Item.from(j)).equals(itemKey(item)))found=true;else next.put(j);}if(!found)next.put(item.json());put("favorites",next);}
    /**
     * 删除一条观看记录。
     *
     * 记录与它的续播进度是一体的：只删记录不清进度的话，
     * 从别的入口重新打开同一部片子会接着上次的进度跳，用户会以为「记录没删掉」。
     * 所以这里连带把 position: 键一起清掉。
     */
    public boolean removeHistory(String url){JSONArray old=array("history"),next=new JSONArray();boolean removed=false;for(int n=0;n<old.length();n++){JSONObject j=old.optJSONObject(n);if(j==null)continue;if(!removed&&j.optString("url").equals(url)){removed=true;continue;}next.put(j);}if(removed){put("history",next);prefs.edit().remove("position:"+url).apply();}return removed;}
    /** 清空全部观看记录（连带清掉这些记录的续播进度） */
    public int clearHistory(){JSONArray old=array("history");SharedPreferences.Editor editor=prefs.edit();for(int n=0;n<old.length();n++){JSONObject j=old.optJSONObject(n);if(j!=null&&!j.optString("url").isEmpty())editor.remove("position:"+j.optString("url"));}editor.remove("routeStats").putString("history","[]").apply();return old.length();}
    public List<Catalog.Item> items(String key){List<Catalog.Item> out=new ArrayList<>();JSONArray a=array(key);for(int n=0;n<a.length();n++)if(a.optJSONObject(n)!=null)out.add(Catalog.Item.from(a.optJSONObject(n)));return out;}
}
