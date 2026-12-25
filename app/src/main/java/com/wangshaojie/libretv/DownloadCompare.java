package com.wangshaojie.libretv;

import android.app.*;
import android.widget.*;
import android.text.format.Formatter;
import java.net.URL;
import java.util.*;
import java.util.concurrent.*;

/** Runs only after explicit consent. Never probe two routes at once on the same connection. */
@androidx.media3.common.util.UnstableApi
final class DownloadCompare {
    private static final ExecutorService worker=Executors.newSingleThreadExecutor();
    private static boolean valid(Activity a){return !a.isFinishing()&&!a.isDestroyed();}
    private static boolean stopped(Probe.Session probe){
        return probe.cancelled()||Thread.currentThread().isInterrupted()||DownloadTraffic.waiting();
    }
    static void offer(Activity a,List<Catalog.Item> picked){
        if(!valid(a)||picked.isEmpty())return;
        Catalog.Item first=picked.get(0);
        List<List<Catalog.Item>> routes=new ArrayList<>();
        List<Catalog.Item> sources=new ArrayList<>();
        if(a instanceof DetailActivity){
            DetailActivity d=(DetailActivity)a;
            routes.addAll(d.downloadRoutes());
            for(Catalog.Item it:d.downloadSources())if(!it.source.equals(first.source))sources.add(it);
        }else if(a instanceof PlayerActivity)sources.addAll(((PlayerActivity)a).sourcesFor(first));
        if(DownloadTraffic.waiting()||sources.isEmpty()&&routes.size()<2){
            Offline.enqueueReady(a,picked);return;
        }
        UiDialog.list(a,"下载 "+picked.size()+" 集",new String[]{"直接使用所选线路","逐集比较同画质线路 · 会产生额外流量"},-1,n->{
            if(n==0)Offline.enqueueReady(a,picked);
            else compare(a,picked,routes,sources);
        });
    }
    static Catalog.Item child(Catalog.Item it,String address)throws Exception{
        URL from=new URL(it.url),to=new URL(address);
        if(!to.getProtocol().matches("https?")||to.getUserInfo()!=null)return null;
        Catalog.Item copy=Catalog.Item.from(it.json());copy.url=address;
        if(!from.getHost().equalsIgnoreCase(to.getHost())||!from.getProtocol().equals(to.getProtocol())||from.getPort()!=to.getPort())
            copy.headers.clear();
        return copy;
    }
    static final class Result {
        Catalog.Item choice;
        long base,top;
        int samples;
        Result(Catalog.Item current){choice=current;}
    }
    static Result select(Activity a,Catalog.Item original,List<Catalog.Item> candidates,Probe.Session probe){
        Result r=new Result(original);
        if(candidates.isEmpty()||stopped(probe))return r;
        try{
            TrackPlan p=TrackPlan.inspect(original);
            List<androidx.media3.common.StreamKey> keys=TrackPlan.keys(original);
            TrackPlan.Pick video=p.chosen(p.video,keys);
            TrackPlan.Pick audio=video==null?null:p.chosen(p.tracks(video),keys);
            boolean adaptive=!p.video.isEmpty();
            Catalog.Item sample=original;
            String format="";
            if(adaptive){
                if(video==null||video.media.isEmpty()||!video.match.matches("[1-9][0-9]*x[1-9][0-9]*\\|.*")
                    ||audio==null&&!p.tracks(video).isEmpty())return r;
                sample=child(original,video.media);format=video.match;
            }else{
                if(!keys.isEmpty()||original.url.toLowerCase(Locale.ROOT).split("\\?")[0].endsWith(".mpd"))return r;
                format=DownloadPlan.identify(a,original);
            }
            if(sample==null||format.isEmpty()||stopped(probe))return r;
            r.base=r.top=probe.measure(sample);
            if(r.base<=0)return r;
            for(Catalog.Item candidate:candidates){
                if(stopped(probe))break;
                if(!Rules.sameEpisode(original,candidate))continue;
                try{
                    TrackPlan other=TrackPlan.inspect(candidate);
                    Catalog.Item target=candidate,media=candidate;
                    if(adaptive){
                        TrackPlan.Pick v=TrackPlan.match(other.video,video);
                        if(v==null||v.media.isEmpty())continue;
                        if(video.bitrate>0&&v.bitrate<video.bitrate)continue;
                        List<TrackPlan.Pick> sounds=other.tracks(v);
                        TrackPlan.Pick sound=TrackPlan.match(sounds,audio);
                        if(audio!=null&&sound==null||audio==null&&!sounds.isEmpty())continue;
                        target=TrackPlan.with(candidate,v,sound);
                        media=child(candidate,v.media);
                    }else if(!other.video.isEmpty()||!format.equals(DownloadPlan.identify(a,candidate)))continue;
                    if(media==null||stopped(probe))continue;
                    long speed=probe.measure(media);
                    if(speed>0)r.samples++;
                    if(DownloadPlan.faster(format,format,r.base,speed)&&speed>r.top){
                        r.choice=target;r.top=speed;
                    }
                }catch(Exception ignored){/* Unavailable candidates never replace the selected route. */}
            }
        }catch(Exception ignored){/* No verified profile or baseline. */}
        return r;
    }
    private static String rate(Activity a,long speed){
        return Formatter.formatShortFileSize(a,speed)+"/s";
    }
    static void compare(Activity a,List<Catalog.Item> picked,List<List<Catalog.Item>> routes,List<Catalog.Item> sources){
        Probe.Session probe=new Probe.Session();
        TextView progress=Ui.label(a,"正在查找同集线路…",15,Ui.MUTED);
        Dialog dialog=UiDialog.custom(a,"逐集测速",progress,"直接用原线路",()->Offline.enqueueReady(a,picked));
        Future<?> task=worker.submit(()->{
            int fetched=0;
            for(Catalog.Item film:sources){
                if(stopped(probe)||fetched>=3)break;
                if(film.source.isEmpty()||film.vodId.isEmpty())continue;
                fetched++;
                try{
                    String json=probe.text(MainActivity.cmsUrl(film.source,"videolist","ids",film.vodId));
                    routes.addAll(Catalog.episodes(json,film.source,film.sourceName).values());
                }catch(Exception ignored){}
            }
            List<Catalog.Item> winners=new ArrayList<>();
            StringBuilder lines=new StringBuilder();int faster=0;
            for(Catalog.Item original:picked){
                if(stopped(probe)||!valid(a))break;
                int step=winners.size()+1;
                a.runOnUiThread(()->progress.setText("正在比较 "+step+" / "+picked.size()+" 集\n"+original.title));
                Result r=select(a,original,DownloadPlan.alternatives(original,routes),probe);
                winners.add(r.choice);
                if(r.choice!=original)faster++;
                lines.append("\n\n").append(original.title).append("\n");
                if(r.samples==0){
                    if(r.base>0)lines.append(rate(a,r.base)).append("  ");
                    lines.append("未确认同画质备用线路，保留原线路");
                }
                else{
                    lines.append(rate(a,r.base));
                    if(r.choice!=original)lines.append(" → ").append(rate(a,r.top)).append("  ").append(r.choice.sourceName).append(" ").append(r.choice.line);
                    else lines.append("  保留原线路");
                }
            }
            final int changed=faster;
            a.runOnUiThread(()->{
                if(!valid(a)||!dialog.isShowing())return;
                dialog.dismiss();
                if(winners.size()!=picked.size()||DownloadTraffic.waiting()){
                    Ui.toast(a,"测速中止，未加入下载队列");return;
                }
                String text="共 "+picked.size()+" 集，建议切换 "+changed+" 集。仅采用样本速度提升超过 15% 的同画质线路。"+lines;
                if(changed==0)UiDialog.confirm(a,"测速结果",text,"取消","使用原线路",()->Offline.enqueueReady(a,picked));
                else UiDialog.measuredRoutes(a,text,()->Offline.enqueueReady(a,picked),()->Offline.enqueueReady(a,winners));
            });
        });
        dialog.setOnDismissListener(d->{probe.cancel();task.cancel(true);});
    }
}
