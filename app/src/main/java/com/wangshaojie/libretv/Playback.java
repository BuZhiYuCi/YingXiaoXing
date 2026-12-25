package com.wangshaojie.libretv;

import android.content.*;
import java.io.*;
import java.util.*;
import org.json.*;

@androidx.media3.common.util.UnstableApi
final class Playback {
    static void open(Context context,List<Catalog.Item> items,int index){open(context,items,index,java.util.Collections.emptyList());}
    static void open(Context context,List<Catalog.Item> items,int index,List<Catalog.Item> choices){
        open(context,items,index,choices,false);
    }
    static void open(Context context,List<Catalog.Item> items,int index,List<Catalog.Item> choices,boolean offline){
        if(offline&&!items.isEmpty()){
            items=new ArrayList<>(items);
            index=OfflineEpisodes.sort(items,index);
        }
        JSONArray alternatives=new JSONArray();
        for(Catalog.Item choice:choices){
            JSONObject mini=choice.json();mini.remove("summary");mini.remove("poster");alternatives.put(mini);
            if(alternatives.length()>=16)break;
        }
        try{JSONArray json=new JSONArray();for(Catalog.Item i:items){JSONObject compact=i.json();
            if(i.live&&!i.tvRoutes.isEmpty()){
                JSONArray routes=new JSONArray();for(Catalog.Item alt:i.tvRoutes)routes.put(alt.json());
                compact.put("tvRoutes",routes);
            }
            if(json.length()>0)compact.remove("summary");else if(i.summary.length()>2000)compact.put("summary",i.summary.substring(0,2000));json.put(compact);}File file=new File(context.getCacheDir(),"play-"+UUID.randomUUID()+".json");try(OutputStream out=new FileOutputStream(file)){out.write(json.toString().getBytes("UTF-8"));}context.startActivity(new Intent(context,PlayerActivity.class).putExtra("offline",offline).putExtra("playlistFile",file.getName()).putExtra("index",index).putExtra("alternatives",alternatives.toString()));}
        catch(Exception e){Ui.message(context,"无法打开播放器："+Net.brief(e));}
    }
    static boolean openCompleted(Context context,List<Catalog.Item> episodes,int at,
                                 List<androidx.media3.exoplayer.offline.Download> jobs){
        Map<String,Catalog.Item> cached=new HashMap<>();
        for(androidx.media3.exoplayer.offline.Download job:jobs){
            if(job.state!=androidx.media3.exoplayer.offline.Download.STATE_COMPLETED)continue;
            Catalog.Item copy=Offline.item(job.request);
            if(!copy.live&&copy.url.equals(job.request.uri.toString()))cached.put(copy.url,copy);
        }
        List<Catalog.Item> local=new ArrayList<>();
        int start=-1;
        for(int n=0;n<episodes.size();n++){
            Catalog.Item ep=episodes.get(n),saved=cached.get(ep.url);
            if(ep.live||saved==null||!saved.headers.equals(ep.headers))continue;
            if(!TrackPlan.keys(ep).isEmpty()&&!TrackPlan.keys(ep).equals(TrackPlan.keys(saved)))continue;
            Catalog.Item copy=Catalog.Item.from(ep.json());
            copy.trackKeys=saved.trackKeys;copy.trackLabel=saved.trackLabel;
            if(n==at)start=local.size();
            local.add(copy);
        }
        if(start<0)return false;
        open(context,local,start,Collections.emptyList(),true);
        return true;
    }
    static String read(Context context,String name)throws IOException{
        File file=new File(context.getCacheDir(),name);if(!file.getCanonicalFile().getParentFile().equals(context.getCacheDir().getCanonicalFile()))throw new IOException("无效播放列表");try(InputStream in=new FileInputStream(file);ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>20*1024*1024)throw new IOException("播放列表过大");out.write(b,0,n);}return out.toString("UTF-8");}
    }
}
