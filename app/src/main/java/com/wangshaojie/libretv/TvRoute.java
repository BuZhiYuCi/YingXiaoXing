package com.wangshaojie.libretv;

import org.json.*;

/** One bounded route list per channel. Never advance the channel on a playback failure. */
final class TvRoute {
    private Catalog.Item channel;
    private int index;
    private long bufferingSince=-1;
    static Catalog.Item read(JSONObject row)throws JSONException{
        Catalog.Item item=Catalog.Item.from(row);
        JSONArray routes=row.optJSONArray("tvRoutes");
        if(item.live&&routes!=null)for(int i=0;i<routes.length()&&i<15;i++){
            Catalog.Item alt=Catalog.Item.from(routes.getJSONObject(i));
            if(alt.live&&alt.title.equals(item.title)&&Catalog.httpUrl(alt.url,null)!=null&&!item.url.equals(alt.url))item.tvRoutes.add(alt);
        }
        return item;
    }
    void select(Catalog.Item item){
        if(item!=channel){channel=item;index=0;}
        bufferingSince=-1;
    }
    void reset(){channel=null;index=0;bufferingSince=-1;}
    boolean next(){
        if(channel==null||index>=channel.tvRoutes.size())return false;
        index++;bufferingSince=-1;return true;
    }
    boolean stalled(boolean buffering,long now){
        if(!buffering)bufferingSince=-1;
        else if(bufferingSince<0)bufferingSince=now;
        return bufferingSince>=0&&now-bufferingSince>=15000;
    }
    int position(){return index;}
    Catalog.Item current(){return index==0?channel:channel.tvRoutes.get(index-1);}
    String label(){return channel==null||channel.tvRoutes.isEmpty()?"":"  ·  线路 "+(index+1)+"/"+(channel.tvRoutes.size()+1);}
}
