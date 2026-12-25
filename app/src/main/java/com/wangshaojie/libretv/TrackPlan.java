package com.wangshaojie.libretv;

import android.app.Activity;
import android.net.Uri;
import androidx.media3.common.*;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.upstream.ParsingLoadable;
import androidx.media3.exoplayer.hls.playlist.*;
import androidx.media3.exoplayer.dash.manifest.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.IOException;
import org.json.JSONArray;

/** Resolve media-specific stream indices afresh for each episode. */
@androidx.media3.common.util.UnstableApi
final class TrackPlan {
    private static final ExecutorService scan=Executors.newSingleThreadExecutor();
    static final class Pick {
        final String label,match,group;
        final StreamKey key;
        String media="";
        int bitrate=-1;
        Pick(String text,String id,String group,int g,int n){
            label=text;match=id;this.group=group;key=new StreamKey(0,g,n);
        }
    }
    long durationMs=-1;
    final List<Pick> video=new ArrayList<>(),audio=new ArrayList<>();
    private void addVideo(Format f,String group,int g,int n){
        String resolution=f.height>0?f.height+"p":"视频 "+(n+1);
        String rate=f.bitrate>0?" · "+f.bitrate/1000+" kb/s":"";
        video.add(new Pick(resolution+rate,f.width+"x"+f.height+"|"+f.codecs,group,g,n));
    }
    private void addAudio(Format f,String name,String group,int g,int n){
        String language=f.language==null?"":f.language;
        String label=name==null?"":name;
        String text=label.isEmpty()?language:label+(language.isEmpty()||label.equals(language)?"":" · "+language);
        audio.add(new Pick(text.isEmpty()?"音轨 "+(n+1):text,language+"|"+label+"|"+f.channelCount,group,g,n));
    }
    static TrackPlan hls(HlsMultivariantPlaylist manifest){
        TrackPlan p=new TrackPlan();
        for(int n=0;n<manifest.variants.size();n++){
            HlsMultivariantPlaylist.Variant v=manifest.variants.get(n);
            if((v.format.roleFlags&C.ROLE_FLAG_TRICK_PLAY)==0){
                p.addVideo(v.format,v.audioGroupId,0,n);
                p.video.get(p.video.size()-1).media=v.url.toString();
                p.video.get(p.video.size()-1).bitrate=v.format.bitrate;
            }
        }
        for(int n=0;n<manifest.audios.size();n++){
            HlsMultivariantPlaylist.Rendition a=manifest.audios.get(n);
            if(a.url!=null){
                p.addAudio(a.format,a.name,a.groupId,1,n);
                p.audio.get(p.audio.size()-1).media=a.url.toString();
            }
        }
        return p;
    }
    static TrackPlan dash(DashManifest manifest){
        TrackPlan p=new TrackPlan();
        if(manifest.dynamic||manifest.getPeriodCount()!=1)return p;
        p.durationMs=manifest.durationMs;
        List<AdaptationSet> sets=manifest.getPeriod(0).adaptationSets;
        for(int g=0;g<sets.size();g++){
            AdaptationSet set=sets.get(g);
            for(int n=0;n<set.representations.size();n++){
                Format f=set.representations.get(n).format;
                if(set.type==C.TRACK_TYPE_VIDEO&&(f.roleFlags&C.ROLE_FLAG_TRICK_PLAY)==0)p.addVideo(f,null,g,n);
                else if(set.type==C.TRACK_TYPE_AUDIO)p.addAudio(f,f.label,null,g,n);
                else continue;
                List<Pick> added=set.type==C.TRACK_TYPE_VIDEO?p.video:p.audio;
                Pick pick=added.get(added.size()-1);pick.bitrate=f.bitrate;
                Representation rep=set.representations.get(n);
                try{
                    androidx.media3.exoplayer.dash.DashSegmentIndex idx=rep.getIndex();
                    if(idx!=null&&!rep.baseUrls.isEmpty()){
                        RangedUri first=idx.getSegmentUrl(idx.getFirstSegmentNum());
                        if(first.start==0)pick.media=first.resolveUriString(rep.baseUrls.get(0).url);
                    }
                }catch(RuntimeException unavailable){/* Cannot safely sample this representation. */}
            }
        }
        return p;
    }
    static TrackPlan inspect(Catalog.Item it)throws IOException{
        if(DownloadTraffic.waiting())throw new IOException("等待 Wi-Fi");
        Uri u=Uri.parse(it.url);
        String path=String.valueOf(u.getPath()).toLowerCase(Locale.ROOT);
        DefaultHttpDataSource net=new DefaultHttpDataSource.Factory().setUserAgent(Net.BROWSER_UA)
            .setAllowCrossProtocolRedirects(true).setDefaultRequestProperties(it.headers)
            .setConnectTimeoutMs(5000).setReadTimeoutMs(6000).createDataSource();
        if(path.endsWith(".mpd"))return dash(ParsingLoadable.load(net,new DashManifestParser(),u,C.DATA_TYPE_MANIFEST));
        if(path.endsWith(".m3u8")){
            HlsPlaylist m=ParsingLoadable.load(net,new HlsPlaylistParser(),u,C.DATA_TYPE_MANIFEST);
            if(m instanceof HlsMultivariantPlaylist)return hls((HlsMultivariantPlaylist)m);
        }
        return new TrackPlan();
    }
    List<Pick> tracks(Pick v){
        List<Pick> result=new ArrayList<>();
        for(Pick a:audio)if(Objects.equals(v.group,a.group))result.add(a);
        return result;
    }
    static List<StreamKey> keys(Catalog.Item it){
        List<StreamKey> keys=new ArrayList<>();
        try{
            JSONArray list=new JSONArray(it.trackKeys);
            for(int i=0;i<list.length();i++){
                JSONArray k=list.getJSONArray(i);keys.add(new StreamKey(k.getInt(0),k.getInt(1),k.getInt(2)));
            }
        }catch(Exception invalid){keys.clear();}
        return keys;
    }
    static Catalog.Item with(Catalog.Item it,Pick video,Pick audio){
        Catalog.Item copy=Catalog.Item.from(it.json());
        JSONArray values=new JSONArray();
        for(Pick p:new Pick[]{video,audio})if(p!=null)
            values.put(new JSONArray(Arrays.asList(0,p.key.groupIndex,p.key.streamIndex)));
        copy.trackKeys=values.toString();
        copy.trackLabel=video.label+(audio==null?"":" · "+audio.label);
        return copy;
    }
    Pick chosen(List<Pick> options,List<StreamKey> keys){
        if(keys.isEmpty())return options.size()==1?options.get(0):null;
        for(Pick p:options)if(keys.contains(p.key))return p;
        return null;
    }
    static Pick match(List<Pick> options,Pick chosen){
        if(chosen==null||chosen.match.startsWith("||")||chosen.match.startsWith("-1x-1"))return null;
        Pick found=null;
        for(Pick p:options)if(p.match.equals(chosen.match)){
            if(p.label.equals(chosen.label))return p;
            if(found!=null)return null;
            found=p;
        }
        return found;
    }
    private static boolean valid(Activity a){return !a.isFinishing()&&!a.isDestroyed();}
    interface Choice {void pick(Pick selected);}
    static void choose(Activity a,String title,List<Pick> picks,Choice callback){
        if(picks.size()<=1){callback.pick(picks.isEmpty()?null:picks.get(0));return;}
        String[] labels=new String[picks.size()];
        for(int n=0;n<labels.length;n++)labels[n]=picks.get(n).label;
        UiDialog.list(a,title,labels,-1,n->callback.pick(picks.get(n)));
    }
    static void begin(Activity a,List<Catalog.Item> items){
        if(items.isEmpty())return;
        DownloadTraffic.monitor(a,new Store(a).object("preferences").optBoolean("wifiOnly"));
        Catalog.Item first=items.get(0);
        String path=String.valueOf(Uri.parse(first.url).getPath()).toLowerCase(Locale.ROOT);
        if(!path.endsWith(".m3u8")&&!path.endsWith(".mpd")){
            DownloadCompare.offer(a,items);return;
        }
        if(DownloadTraffic.waiting()){
            UiDialog.confirm(a,"等待 Wi-Fi","当前无法读取音轨及画质。可先按原始清单排队，或连接 Wi-Fi 后再选择。","取消","原始清单排队",()->DownloadCompare.offer(a,items));return;
        }
        Ui.toast(a,"正在读取下载画质和音轨…");
        scan.execute(()->{
            try{
                TrackPlan p=inspect(first);
                a.runOnUiThread(()->{
                    if(!valid(a))return;
                    if(p.video.isEmpty()||p.video.size()==1&&p.tracks(p.video.get(0)).size()<=1){
                        DownloadCompare.offer(a,items);return;
                    }
                    choose(a,"下载画质",p.video,v->choose(a,"下载音轨",p.tracks(v),sound->batch(a,items,v,sound)));
                });
            }catch(Exception error){
                a.runOnUiThread(()->{if(valid(a))UiDialog.confirm(a,"未能读取轨道","按原始清单下载可能占用更多空间。","取消","按原始清单下载",()->DownloadCompare.offer(a,items));});
            }
        });
    }
    private static void batch(Activity a,List<Catalog.Item> items,Pick v,Pick sound){
        List<Catalog.Item> resolved=new ArrayList<>();resolved.add(with(items.get(0),v,sound));
        if(items.size()==1){DownloadCompare.offer(a,resolved);return;}
        Ui.toast(a,"正在逐集匹配所选轨道…");
        scan.execute(()->{
            for(int i=1;i<items.size();i++){
                if(!valid(a))return;
                try{
                    Catalog.Item item=items.get(i);
                    TrackPlan p=inspect(item);Pick video=match(p.video,v);
                    if(video==null)continue;
                    List<Pick> tracks=p.tracks(video);Pick audio=match(tracks,sound);
                    if(sound!=null&&audio==null||sound==null&&!tracks.isEmpty())continue;
                    resolved.add(with(item,video,audio));
                }catch(Exception unavailable){/* Ask before submitting partial selections. */}
            }
            a.runOnUiThread(()->{
                if(!valid(a))return;
                if(resolved.size()==items.size())DownloadCompare.offer(a,resolved);
                else UiDialog.confirm(a,"部分剧集无法匹配","已匹配 "+resolved.size()+" / "+items.size()+" 集。其余剧集不会自动换成其他画质或音轨。","取消","仅下载匹配集",()->DownloadCompare.offer(a,resolved));
            });
        });
    }
}
