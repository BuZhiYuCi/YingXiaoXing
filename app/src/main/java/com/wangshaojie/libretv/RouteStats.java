package com.wangshaojie.libretv;

import org.json.*;
import java.util.*;
import androidx.media3.datasource.*;
import android.os.SystemClock;

/** Rolling quality history, local only. Search API latency is not a playback metric. */
@androidx.media3.common.util.UnstableApi
final class RouteStats {
    private static final long WEEK=7L*86400000;
    private final Store store;
    private final JSONObject data;
    RouteStats(Store store){this.store=store;data=store.object("routeStats");}
    static String source(Catalog.Item i){
        return i.source.isEmpty()?android.net.Uri.parse(i.url).getHost():i.source;
    }
    private static String key(Catalog.Item it,boolean exact){
        return new JSONArray(Arrays.asList(source(it),exact?it.line:"")).toString();
    }
    private static String series(Catalog.Item it){
        return new JSONArray(Arrays.asList(Catalog.titleKey(Catalog.seriesTitle(it)),it.year,
            it.year.isEmpty()?it.source+"|"+it.vodId:"")).toString();
    }
    private JSONObject valid(String k){
        JSONObject j=data.optJSONObject(k);
        return j!=null&&System.currentTimeMillis()-j.optLong("time")<WEEK?j:null;
    }
    private void record(String k,int result,long first,long rate,int stalls)throws JSONException{
        JSONObject j=valid(k);if(j==null)j=new JSONObject();
        if(result!=0){
            double success=result>0?1:0;
            j.put("reliability",.65*j.optDouble("reliability",.75)+.35*success);
        }
        if(first>0)j.put("first",Math.round(.4*j.optLong("first",first)+.6*first));
        if(rate>0)j.put("rate",Math.round(.4*j.optLong("rate",rate)+.6*rate));
        if(stalls>0)j.put("stalls",Math.min(5,j.optInt("stalls")+stalls));
        else if(first>0)j.put("stalls",Math.max(0,j.optInt("stalls")-1));
        j.put("time",System.currentTimeMillis());data.put(k,j);
    }
    void observe(Catalog.Item it,int result,long first,long rate,int stalls){
        JSONObject prefs=store.object("preferences");
        if(it.live||prefs.optBoolean("incognito")||!prefs.optBoolean("smartRoute",true))return;
        try{
            record(key(it,false),result,first,rate,stalls);
            if(!it.line.isEmpty())record(key(it,true),result,first,rate,stalls);
            JSONObject prev=valid(series(it));
            if(first>0&&result>0&&stalls==0)data.put(series(it),new JSONObject().put("winner",key(it,true)).put("source",key(it,false)).put("time",System.currentTimeMillis()));
            if((stalls>0||result<0)&&prev!=null&&key(it,true).equals(prev.optString("winner")))data.remove(series(it));
            while(data.length()>240){
                long earliest=Long.MAX_VALUE;String victim=null;
                for(Iterator<String> iter=data.keys();iter.hasNext();){
                    String k=iter.next();JSONObject row=data.optJSONObject(k);
                    long t=row==null?0:row.optLong("time");if(t<earliest){earliest=t;victim=k;}
                }
                if(victim==null)break;data.remove(victim);
            }
            store.putObject("routeStats",data);
        }catch(JSONException ignored){}
    }
    double score(Catalog.Item it){
        JSONObject j=valid(key(it,true));if(j==null)j=valid(key(it,false));
        if(j==null)return 50;
        double reliability=j.optDouble("reliability",.75);
        double startup=25.0/(1+j.optLong("first",1800)/1500.0);
        double speed=20*Math.min(1,j.optLong("rate",400000)/2000000.0);
        JSONObject win=valid(series(it));
        boolean liked=win!=null&&(it.line.isEmpty()?key(it,false).equals(win.optString("source")):key(it,true).equals(win.optString("winner")));
        return 50*reliability+startup+speed-12*j.optInt("stalls")+(liked?8:0);
    }
    void rank(List<Catalog.Item> items){
        Collections.sort(items,(a,b)->Double.compare(score(b),score(a)));
    }
    String best(Map<String,List<Catalog.Item>> options){
        String winner=null;double top=-Double.MAX_VALUE;
        for(Map.Entry<String,List<Catalog.Item>> e:options.entrySet()){
            if(e.getValue().isEmpty())continue;
            double quality=score(e.getValue().get(0));
            if(quality>top){top=quality;winner=e.getKey();}
        }
        return winner;
    }
    static final class Meter implements TransferListener {
        private long window,total,bytes,rate,at;
        public void onTransferInitializing(DataSource d,DataSpec s,boolean network){}
        public synchronized void onTransferStart(DataSource d,DataSpec s,boolean network){
            if(network){if(total++==0){window=SystemClock.elapsedRealtime();bytes=0;}}
        }
        public synchronized void onBytesTransferred(DataSource d,DataSpec s,boolean network,int amount){
            if(!network)return;
            bytes+=amount;long now=SystemClock.elapsedRealtime();
            if(now-window>=500)sample(now);
        }
        private void sample(long now){
            if(bytes>=8192&&now>window){
                long current=bytes*1000/(now-window);
                rate=rate==0?current:(rate+current)/2;at=now;
                bytes=0;window=now;
            }
        }
        public synchronized void onTransferEnd(DataSource d,DataSpec s,boolean network){
            if(network&&--total==0)sample(SystemClock.elapsedRealtime());
        }
        synchronized long average(){return rate;}
        synchronized long recent(){return SystemClock.elapsedRealtime()-at<4000?rate:0;}
    }
    static final class Stall {
        long since=-1;
        boolean noted,handled;
        void reset(){since=-1;noted=false;handled=false;}
        int update(boolean waiting,boolean auto,long now){
            if(!waiting){reset();return 0;}
            if(since<0)since=now;
            if(!noted&&now-since>=5000){noted=true;return 1;}
            if(!handled&&auto&&now-since>=10000){handled=true;return 2;}
            return 0;
        }
    }
}
