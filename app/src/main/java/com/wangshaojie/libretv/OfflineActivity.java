package com.wangshaojie.libretv;

import android.app.Activity;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.media3.exoplayer.offline.*;
import java.util.*;

@androidx.media3.common.util.UnstableApi
public final class OfflineActivity extends Activity {
    private final List<Download> jobs=new ArrayList<>(),allJobs=new ArrayList<>();
    private final Map<String,List<Download>> folders=new LinkedHashMap<>();
    private String folder;
    private boolean bySeries=true;
    private Button mode;
    private boolean overview(){return bySeries&&folder==null&&!selecting;}
    private String key(Download job){return Library.key(Offline.item(job.request));}
    private void rebuild(){
        folders.clear();jobs.clear();
        for(Download job:allJobs){
            String key=key(job);
            if(!folders.containsKey(key))folders.put(key,new ArrayList<>());
            folders.get(key).add(job);
        }
        if(folder!=null&&!folders.containsKey(folder)){folder=null;selecting=false;selected.clear();}
        jobs.addAll(folder==null?allJobs:folders.get(folder));
        if(folder!=null){
            Map<Download,Integer> order=new IdentityHashMap<>();
            for(Download job:jobs)order.put(job,OfflineEpisodes.order(Offline.item(job.request)));
            Collections.sort(jobs,(a,b)->Integer.compare(order.get(a),order.get(b)));
        }
        mode.setText(bySeries?"全部任务":"按剧查看");
        ((TextView)normalBar.getChildAt(1)).setText(folder==null?"离线缓存":Catalog.seriesTitle(Offline.item(jobs.get(0).request)));
        if(overview()){
            jobs.clear();
            for(List<Download> group:folders.values())jobs.add(group.get(0));
        }
    }
    private void changeView(){
        rebuild();syncSelection();list.setSelection(0);
    }
    private View seriesCard(Download first){
        List<Download> entries=folders.get(key(first));
        long bytes=0,rate=0,expected=0;int done=0,failed=0;
        boolean unknown=false,approx=false;
        for(Download job:entries){
            long amount=amounts.get(job.request.id);
            bytes=DownloadPlan.add(bytes,amount);
            long length=job.state==Download.STATE_COMPLETED?amount:total(job,amount);
            if(length<=0)unknown=true;else expected=DownloadPlan.add(expected,length);
            if(job.state!=Download.STATE_COMPLETED&&job.contentLength<=0)approx=true;
            Long speed=rates.get(job.request.id);if(speed!=null)rate+=speed;
            if(job.state==Download.STATE_COMPLETED)done++;
            if(job.state==Download.STATE_FAILED)failed++;
        }
        Catalog.Item it=Offline.item(first.request);
        LinearLayout card=Ui.row(this);Ui.padding(card,12);
        card.setBackground(Ui.control(Ui.CARD,Ui.ACCENT_SOFT,18));
        ImageView art=new ImageView(this);art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setBackground(Ui.shape(Ui.ACCENT_SOFT,0,12));art.setClipToOutline(true);
        if(!it.poster.isEmpty())Images.load(this,it.poster,art);
        else{art.setImageDrawable(new NavIcon("download",dp(26),Ui.ACCENT_DEEP));art.setScaleType(ImageView.ScaleType.CENTER);}
        card.addView(art,new LinearLayout.LayoutParams(dp(64),dp(90)));
        LinearLayout text=Ui.column(this);text.setPadding(dp(14),0,dp(6),0);
        TextView name=Ui.label(this,Catalog.seriesTitle(it),16,Ui.TEXT);name.setMaxLines(3);Ui.filmTitle(name,Catalog.seriesTitle(it));
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);name.setTypeface(null,android.graphics.Typeface.BOLD);
        text.addView(name);text.addView(Ui.gap(this,7));
        String volume=size(bytes);
        if(done<entries.size())volume+=unknown?" / 总量未知":" / "+(approx?"约 ":"")+size(expected);
        text.addView(Ui.label(this,"已缓存 "+done+" / "+entries.size()+" 集    ·    "+volume,13,Ui.MUTED));
        text.addView(Ui.gap(this,5));
        String hint=rate>0?"下载中  "+DownloadRate.format(rate):failed>0?failed+" 集失败，点按管理":done==entries.size()?"可离线观看":status(first);
        if(entries.size()==1)hint+=remaining(first,bytes,total(first,bytes));
        text.addView(Ui.label(this,hint,13,failed>0?Ui.BAD:Ui.ACCENT_DEEP));
        card.addView(text,new LinearLayout.LayoutParams(0,-2,1));
        ImageView arrow=new ImageView(this);arrow.setImageDrawable(new NavIcon("chevron",dp(18),Ui.FAINT));card.addView(arrow);
        return card;
    }
    // Freeze the row values together with the header; Media3 updates progress in place.
    private final Map<String,Long> rates=new HashMap<>(),etaRates=new HashMap<>(),amounts=new HashMap<>();
    private final Set<String> selected=new LinkedHashSet<>();
    private LinearLayout normalBar,selectionBar,tools;
    private TextView count;
    private Button all,remove;
    private TextView selectedBytes;
    private boolean selecting;
    private ListView list;
    private TextView summary;
    private OfflineSpace space;
    private String info="正在读取缓存…";
    private boolean visible;
    private int moving=-1,target=-1;
    private boolean dragRow(View view,int position){
        if(selecting||!DownloadQueue.active(jobs.get(position)))return false;
        if(bySeries){Ui.toast(this,"切到「全部任务」可跨剧拖动排序");return true;}
        moving=position;target=position;
        android.content.ClipData data=android.content.ClipData.newPlainText("排序","队列");
        if(!view.startDrag(data,new View.DragShadowBuilder(view),this,0)){moving=-1;return false;}
        generation++;list.removeCallbacks(tick);
        return true;
    }
    private boolean onDrag(View view,DragEvent event){
        if(event.getLocalState()!=this||moving<0)return false;
        switch(event.getAction()){
            case DragEvent.ACTION_DRAG_LOCATION:
                int y=(int)event.getY();
                if(y<dp(44))list.smoothScrollBy(-dp(24),80);
                if(y>list.getHeight()-dp(44))list.smoothScrollBy(dp(24),80);
                int row=list.pointToPosition((int)event.getX(),y);
                if(row>=0&&row<jobs.size()&&DownloadQueue.active(jobs.get(row))){
                    target=row;
                    summary.setText("松开移至第 "+(row+1)+" 位  ·  "+Offline.item(jobs.get(moving).request).title);
                }
                break;
            case DragEvent.ACTION_DROP:
                if(target!=moving){Offline.queue.move(jobs,moving,target);adapter.notifyDataSetChanged();}
                break;
            case DragEvent.ACTION_DRAG_ENDED:
                moving=-1;summary.setText(info);if(visible)list.postDelayed(tick,250);break;
        }
        return true;
    }
    private int generation;
    private int dp(int n){return Ui.dp(this,n);}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        Ui.palette(this,new Store(this).object("preferences"));
        LinearLayout page=Ui.column(this);Ui.inset(this,page);
        normalBar=Ui.topBar(this,"离线缓存",this::onBackPressed,null);
        mode=Ui.link(this,"全部任务",()->{bySeries=!bySeries;folder=null;changeView();});
        normalBar.addView(mode);
        normalBar.addView(Ui.link(this,"选择",()->{
            if(completed().isEmpty())Ui.toast(this,"还没有已完成的缓存");
            else {selecting=true;changeView();}
        }));
        page.addView(normalBar);
        selectionBar=Ui.row(this);
        selectionBar.addView(Ui.link(this,"取消",this::cancelSelection));
        count=Ui.heading(this,"已选 0 项");count.setGravity(Gravity.CENTER);count.setTextSize(16);
        selectionBar.addView(count,new LinearLayout.LayoutParams(0,-2,1));
        all=Ui.link(this,"全选",()->{
            Set<String> ids=completed();
            if(selected.containsAll(ids))selected.clear();else selected.addAll(ids);
            syncSelection();
        });
        selectionBar.addView(all);
        page.addView(selectionBar,new LinearLayout.LayoutParams(-1,dp(58)));
        summary=Ui.label(this,"正在读取缓存…",13,Ui.MUTED);
        summary.setPadding(dp(3),dp(5),dp(3),0);
        summary.setLineSpacing(dp(4),1);
        int gutter=dp(Math.max(16,(getResources().getConfiguration().screenWidthDp-760)/2));
        LinearLayout.LayoutParams head=new LinearLayout.LayoutParams(-1,-2);head.setMargins(gutter,dp(4),gutter,dp(4));
        space=new OfflineSpace(this,allJobs);
        page.addView(space.card,head);
        LinearLayout.LayoutParams stats=new LinearLayout.LayoutParams(-1,-2);
        stats.setMargins(gutter,0,gutter,0);page.addView(summary,stats);
        list=new ListView(this);list.setPadding(gutter,dp(12),gutter,dp(16));
        list.setClipToPadding(false);list.setDivider(null);list.setDividerHeight(dp(10));
        list.setAdapter(adapter);list.setOnDragListener(this::onDrag);
        list.setOnItemClickListener((p,v,k,id)->{
            Download job=jobs.get(k);
            if(overview()&&folders.get(key(job)).size()>1){folder=key(job);changeView();return;}
            if(selecting)toggle(job);else actions(job);
        });
        list.setOnItemLongClickListener((p,v,k,id)->{
            Download job=jobs.get(k);
            if(overview()&&folders.get(key(job)).size()>1){
                folder=key(job);
                for(Download ep:folders.get(folder))if(ep.state==Download.STATE_COMPLETED){selecting=true;selected.add(ep.request.id);}
                changeView();return true;
            }
            if(job.state!=Download.STATE_COMPLETED)return dragRow(v,k);
            selecting=true;rebuild();toggle(job);return true;
        });
        page.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        tools=Ui.row(this);Ui.padding(tools,12);tools.setBackgroundColor(Ui.SURFACE);
        selectedBytes=Ui.label(this,"",14,Ui.MUTED);selectedBytes.setPadding(dp(8),0,0,0);
        remove=Ui.primary(this,"删除",this::deleteSelected);
        remove.setTextColor(Ui.night?0xff441218:0xffffffff);
        remove.setBackground(Ui.control(Ui.night?Ui.BAD:0xffc5394e,0xffae3044,16));
        tools.addView(selectedBytes,new LinearLayout.LayoutParams(0,-2,1.55f));
        tools.addView(new View(this),new LinearLayout.LayoutParams(dp(10),1));
        tools.addView(remove,new LinearLayout.LayoutParams(0,dp(48),1));
        page.addView(tools);
        syncSelection();
        setContentView(page);
    }
    private Set<String> completed(){
        Set<String> ids=new LinkedHashSet<>();
        for(Download d:(folder==null?allJobs:jobs))if(d.state==Download.STATE_COMPLETED)ids.add(d.request.id);
        return ids;
    }
    private void toggle(Download d){
        if(d.state!=Download.STATE_COMPLETED){Ui.toast(this,"只能选择已缓存完成的视频");return;}
        if(!selected.add(d.request.id))selected.remove(d.request.id);
        syncSelection();
    }
    private void cancelSelection(){
        selected.clear();selecting=false;changeView();
    }
    @Override public void onBackPressed(){
        if(selecting)cancelSelection();else if(folder!=null){folder=null;changeView();}else super.onBackPressed();
    }
    private void syncSelection(){
        Set<String> ids=completed();
        selected.retainAll(ids);
        if(ids.isEmpty()&&selecting){selecting=false;rebuild();}
        normalBar.setVisibility(selecting?View.GONE:View.VISIBLE);
        selectionBar.setVisibility(selecting?View.VISIBLE:View.GONE);
        tools.setVisibility(selecting?View.VISIBLE:View.GONE);
        space.card.setVisibility(selecting?View.GONE:View.VISIBLE);
        summary.setVisibility(selecting?View.GONE:View.VISIBLE);
        String display=info;
            if(!allJobs.isEmpty()&&DownloadQueue.active(allJobs.get(0)))display+=DownloadTraffic.waiting()?"\n仅用 Wi-Fi 下载 · 正在等待连接":bySeries?"\n切到全部任务可拖动排序":"\n长按下载任务拖动排序";
        if(folder!=null){
            long bytes=0,rate=0;
            for(Download job:jobs){
                bytes+=job.getBytesDownloaded();
                Long speed=rates.get(job.request.id);if(speed!=null)rate+=speed;
            }
            display="已缓存 "+ids.size()+" / "+jobs.size()+" 项   ·   "+size(bytes)+"   ·   按集数排列"+(rate>0?"\n下载速度 "+DownloadRate.format(rate):"");
        }
        summary.setText(display);
        count.setText("已选 "+selected.size()+" 项");
        all.setText(selected.containsAll(ids)?"取消全选":"全选");
        long bytes=0;
        for(String id:selected)bytes+=amounts.get(id);
        selectedBytes.setText(selected.isEmpty()?"请选择已缓存的视频":"已选大小  "+size(bytes));
        remove.setEnabled(!selected.isEmpty());
        remove.setAlpha(selected.isEmpty()?0.4f:1f);
        adapter.notifyDataSetChanged();
    }
    private void deleteSelected(){
        final Set<String> ids=new LinkedHashSet<>(selected);
        if(ids.isEmpty())return;
        UiDialog.confirm(this,"删除 "+ids.size()+" 项缓存？","删除后需要重新下载才能离线观看。收藏和观看记录不会删除。","取消","删除",()->{
            ids.retainAll(completed());
            for(String id:ids)DownloadService.sendRemoveDownload(this,PlanetService.class,id,false);
            cancelSelection();list.removeCallbacks(tick);list.postDelayed(tick,350);
        });
    }
    @Override protected void onStart(){
        super.onStart();visible=true;refresh();
        DownloadManager m=Offline.manager(this);
        DownloadTraffic.refresh(this);
        if(m.getDownloadsPaused())DownloadService.sendResumeDownloads(this,PlanetService.class,false);
    }
    @Override protected void onStop(){visible=false;generation++;list.removeCallbacks(tick);super.onStop();}
    private final Runnable tick=this::refresh;
    private void refresh(){
        int token=++generation;
        list.removeCallbacks(tick);
        Offline.query(this,result->{
            if(!visible||token!=generation)return;
            Offline.queue.sort(result);
            allJobs.clear();allJobs.addAll(result);rebuild();
            int done=0;
            rates.clear();etaRates.clear();amounts.clear();
            long total=0;
            for(Download j:allJobs){
                if(j.state==Download.STATE_COMPLETED)done++;
                long amount=j.getBytesDownloaded();
                amounts.put(j.request.id,amount);
                if(j.state==Download.STATE_DOWNLOADING){
                    long speed=DownloadRate.rate(j);
                    etaRates.put(j.request.id,DownloadRate.etaRate(j));
                    rates.put(j.request.id,speed);total+=speed;
                }
            }
            String speed=rates.isEmpty()?"":"总速度 "+DownloadRate.format(total);
            info=jobs.isEmpty()?"暂无缓存，去影片详情页选择「选集下载」":
                "已完成 "+done+" / "+allJobs.size()+(speed.isEmpty()?"":"    ·    "+speed);
            space.update();

            syncSelection();
            list.postDelayed(tick,done>0&&done==allJobs.size()?5000:1000);
        });
    }
    private String size(long n){return android.text.format.Formatter.formatShortFileSize(this,n);}
    private String status(Download j){
        switch(j.state){
            case Download.STATE_COMPLETED:return "已缓存";
            case Download.STATE_DOWNLOADING:return "下载中"+(j.getPercentDownloaded()<0?"":"  "+(int)j.getPercentDownloaded()+"%")+"  ·  "+DownloadRate.format(rates.get(j.request.id));
            case Download.STATE_FAILED:return "下载失败，点按重试";
            case Download.STATE_STOPPED:return j.stopReason==DownloadQueue.WAIT?(DownloadTraffic.waiting()?"等待 Wi-Fi":"排队中"):"已暂停";
            case Download.STATE_REMOVING:return "正在删除";
            default:return "等待网络或下载空位";
        }
    }
    static long estimate(long length,long downloaded,float percent){
        if(length>0)return length;
        return percent>=1&&percent<100&&downloaded>0?(long)(downloaded*100d/percent):-1;
    }
    static long total(Download d,long bytes){
        if(d.contentLength>0)return d.contentLength>=bytes?d.contentLength:-1;
        float percent=d.getPercentDownloaded();
        long planned=Offline.planned(d.request);
        if(percent<5&&planned>bytes)return planned;
        long derived=estimate(-1,bytes,percent);
        if(derived>bytes)return derived;
        return planned>bytes&&percent<100?planned:-1;
    }
    private String progress(Download d){
        long bytes=amounts.get(d.request.id);
        if(d.state==Download.STATE_COMPLETED)return size(bytes);
        long total=total(d,bytes);
        if(total<=0)return size(bytes)+" / 总量未知";
        String text=size(bytes)+" / "+(d.contentLength<=0?"约 ":"")+size(total);
        return text+remaining(d,bytes,total);
    }
    private String remaining(Download d,long bytes,long total){
        Long rate=etaRates.get(d.request.id);
        if(rate!=null&&rate>0&&total>bytes){
            long secs=1+(total-bytes-1)/rate;
            return "  ·  约剩 "+(secs<60?secs+" 秒":(1+(secs-1)/60)+" 分钟");
        }
        return "";
    }
    private final BaseAdapter adapter=new BaseAdapter(){
        public int getCount(){return jobs.size();}
        public Download getItem(int k){return jobs.get(k);}
        public long getItemId(int k){return k;}
        public View getView(int k,View reuse,ViewGroup parent){
            Download j=jobs.get(k);
            if(overview())return seriesCard(j);
            LinearLayout row=Ui.column(OfflineActivity.this);Ui.padding(row,16);
            android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();
            bg.addState(new int[]{android.R.attr.state_selected},Ui.shape(Ui.ACCENT_SOFT,Ui.ACCENT,16));
            bg.addState(new int[]{android.R.attr.state_pressed},Ui.shape(Ui.ACCENT_SOFT,0,16));
            bg.addState(new int[]{},Ui.shape(Ui.CARD,0,16));row.setBackground(bg);
            TextView name=Ui.label(OfflineActivity.this,Offline.item(j.request).title,16,Ui.TEXT);
            name.setTypeface(null,android.graphics.Typeface.BOLD);row.addView(name);row.addView(Ui.gap(OfflineActivity.this,7));
            Catalog.Item episode=Offline.item(j.request);
            String trackLabel=episode.trackLabel;
            if(folder!=null&&!episode.line.isEmpty())trackLabel=episode.line+(trackLabel.isEmpty()?"":" · "+trackLabel);
            if(!trackLabel.isEmpty())row.addView(Ui.label(OfflineActivity.this,trackLabel,12,Ui.MUTED));
            row.addView(Ui.label(OfflineActivity.this,status(j)+"\n"+progress(j),13,
                j.state==Download.STATE_FAILED?Ui.BAD:Ui.ACCENT_DEEP));
            if(j.state==Download.STATE_DOWNLOADING){
                ProgressBar bar=new ProgressBar(OfflineActivity.this,null,android.R.attr.progressBarStyleHorizontal);
                bar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
                bar.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
                bar.setIndeterminate(j.getPercentDownloaded()<0);bar.setProgress((int)j.getPercentDownloaded());
                row.addView(bar);
            }
            if(!selecting){
                LinearLayout wrap=Ui.row(OfflineActivity.this);row.setBackground(null);wrap.setBackground(bg);
                ImageView icon=new ImageView(OfflineActivity.this);
                boolean done=j.state==Download.STATE_COMPLETED;
                icon.setImageDrawable(new NavIcon(done?"play":j.state==Download.STATE_FAILED?"retry":"download",dp(22),done?Ui.ON_ACCENT:Ui.ACCENT_DEEP));
                icon.setScaleType(ImageView.ScaleType.CENTER);
                icon.setBackground(Ui.shape(done?Ui.ACCENT:Ui.ACCENT_SOFT,0,done?22:14));
                LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(dp(42),dp(42));ip.leftMargin=dp(14);
                wrap.addView(icon,ip);wrap.addView(row,new LinearLayout.LayoutParams(0,-2,1));
                return wrap;
            }
            if(j.state!=Download.STATE_COMPLETED){row.setAlpha(0.5f);return row;}
            boolean checked=selected.contains(j.request.id);
            LinearLayout line=Ui.row(OfflineActivity.this);
            line.setBackground(checked?Ui.shape(Ui.ACCENT_SOFT,Ui.ACCENT,16):bg);
            row.setBackground(null);
            ImageView mark=Ui.selectionMark(OfflineActivity.this,checked);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(23),dp(23));lp.leftMargin=dp(16);
            line.addView(mark,lp);line.addView(row,new LinearLayout.LayoutParams(0,-2,1));
            line.setContentDescription((checked?"已选中，":"未选中，")+name.getText());
            return line;
        }
    };
    private void actions(Download j){
        if(j.state==Download.STATE_REMOVING)return;
        Catalog.Item i=Offline.item(j.request);
        boolean done=j.state==Download.STATE_COMPLETED,failed=j.state==Download.STATE_FAILED,paused=j.state==Download.STATE_STOPPED&&j.stopReason!=DownloadQueue.WAIT;
        if(done){
            List<Catalog.Item> series=new ArrayList<>();int at=0;
            for(Download d:allJobs)if(d.state==Download.STATE_COMPLETED){
                Catalog.Item other=Offline.item(d.request);
                boolean same=d.request.id.equals(j.request.id);
                if(same||Library.key(i).equals(Library.key(other))){
                    if(same)at=series.size();
                    series.add(other);
                }
            }

            Playback.open(this,series,at,Collections.emptyList(),true);
            return;
        }
        String first=failed?"重试下载":paused?"继续下载":"暂停下载";
        UiDialog.list(this,i.title,new String[]{first,"删除缓存","边下边播"},-1,n->{
            if(n==2){Playback.open(this,Collections.singletonList(i),0);return;}
            if(n==1)UiDialog.confirm(this,"删除缓存？",i.title,"取消","删除",
                ()->{DownloadService.sendRemoveDownload(this,PlanetService.class,j.request.id,false);list.postDelayed(tick,450);});
            else if(failed)DownloadService.sendAddDownload(this,PlanetService.class,j.request,true);
            else DownloadService.sendSetStopReason(this,PlanetService.class,j.request.id,paused?0:1,paused);
        });
    }
}
