package com.wangshaojie.libretv;

import android.app.*;
import android.content.*;
import android.content.pm.ActivityInfo;
import android.os.*;

import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * 影片详情页 —— 晨雾白浅色主题。
 *
 * 扁平化：层次靠纯色块（背景色差异）拉开，不靠描边与投影；
 * 强调色只出现在主按钮、当前集和评分上。
 */
@androidx.media3.common.util.UnstableApi
public final class DetailActivity extends Activity {
    // 切源时新请求要能立刻发出去，不能排在旧请求后面等 ——
    // 旧请求即使回来也会被 generation 判定为过期丢弃，所以并发是安全的。
    private final ExecutorService worker=Executors.newFixedThreadPool(3);
    private Catalog.Item item;private LinearLayout body,episodeBox,sourceBox,sourceRow;private TextView state,sourceLine;private Button favorite;
    private LinearLayout resumeCard,summaryCard;
    private TextView synopsis;
    private ScrollView scroll;private int savedScroll;
    private final List<Catalog.Item> choices=new ArrayList<>();private int active=-1;
    private Store store;private List<Catalog.Item> selected=new ArrayList<>();
    /** 请求代次：切源时递增，旧请求的结果回来后直接丢弃，避免覆盖新源的线路 */
    private int generation=0;
    @Override public void onCreate(Bundle saved){super.onCreate(saved);store=new Store(this);Ui.palette(this,store.object("preferences"));if(Ui.tv(this))setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        try{item=Catalog.Item.from(new JSONObject(getIntent().getStringExtra("item")));}catch(Exception e){finish();return;}
        try{JSONArray array=new JSONArray(getIntent().getStringExtra("choices"));for(int n=0;n<array.length();n++)if(array.optJSONObject(n)!=null)choices.add(Catalog.Item.from(array.optJSONObject(n)));}catch(Exception ignored){}
        Catalog.Item pinned=RoutePin.preferred(store,choices,item);
        if(pinned!=null)item=pinned;
        else if(choices.size()>1&&match(item)>=0&&store.object("preferences").optBoolean("smartRoute",true)){
            new RouteStats(store).rank(choices);item=choices.get(0);
        }
        active=match(item);
        if(active>=0)item=choices.get(active);
        LinearLayout root=Ui.column(this);Ui.inset(this,root);
        // 顶栏：返回 + 回首页两个图标按钮，白块（浅色样式，不是深底样式）
        LinearLayout top=Ui.topBar(this,"影片详情",this::finish,this::goHome);
        root.addView(top);
        body=Ui.column(this);
        int side=Ui.dp(this,Ui.tv(this)?20:Math.max(16,(getResources().getConfiguration().screenWidthDp-790)/2));
        body.setPadding(side,Ui.dp(this,4),side,Ui.dp(this,24));
        scroll=Ui.scroll(this,body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);renderHeader(item);
        if(choices.size()>1)renderSources();
        LinearLayout epCard=Ui.panel(this);
        LinearLayout chooser=Ui.row(this);
        state=Ui.heading(this,"加载中…");state.setTextSize(17);chooser.addView(state,new LinearLayout.LayoutParams(0,-2,1));
        Button cache=Ui.soft(this,"选集下载",()->Offline.choose(this,selected));
        cache.setContentDescription("离线缓存，选集下载");
        cache.setCompoundDrawablesWithIntrinsicBounds(new NavIcon("download",Ui.dp(this,18),Ui.ACCENT_DEEP),null,null,null);
        cache.setCompoundDrawablePadding(Ui.dp(this,6));cache.setPadding(Ui.dp(this,12),0,Ui.dp(this,12),0);
        cache.setBackground(Ui.control(Ui.ACCENT_SOFT,Ui.CHIP,18));cache.setTextColor(Ui.ACCENT_DEEP);
        chooser.addView(cache,new LinearLayout.LayoutParams(-2,Ui.dp(this,44)));
        epCard.addView(chooser);
        episodeBox=Ui.column(this);epCard.addView(episodeBox);body.addView(epCard);load();
    }
    /** 在候选片源里找出与给定条目同源的序号；找不到返回 -1。 */
    private int match(Catalog.Item target){for(int n=0;n<choices.size();n++){Catalog.Item c=choices.get(n);if(c.source.equals(target.source)&&c.vodId.equals(target.vodId))return n;}return -1;}
    private static String routeInfo(Catalog.Item item){
        if(item.sourceName.isEmpty())return item.remarks;
        return item.sourceName+(item.remarks.isEmpty()?"":"  ·  "+item.remarks);
    }
    private void renderHeader(Catalog.Item film){
        LinearLayout card=Ui.panel(this);
        android.graphics.drawable.GradientDrawable tint=new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,new int[]{Ui.BANNER,Ui.BRAND});
        tint.setCornerRadius(Ui.dp(this,22));card.setBackground(tint);
        LinearLayout header=Ui.row(this);
        // 封面：浅米灰底，评分徽章叠在右上角
        FrameLayout art=new Ui.RoundedFrame(this,12);art.setBackground(Ui.shape(Ui.CHIP,0));
        ImageView poster=new ImageView(this);poster.setScaleType(ImageView.ScaleType.CENTER_CROP);art.addView(poster,new FrameLayout.LayoutParams(-1,-1));Images.load(this,film.poster,poster);
        header.addView(art,new LinearLayout.LayoutParams(Ui.dp(this,Ui.tv(this)?150:104),Ui.dp(this,Ui.tv(this)?220:156)));
        LinearLayout words=Ui.column(this);
        // 封面与右侧介绍之间留一段空：贴在一起时介绍的第一行像是从海报里长出来的，看着挤
        LinearLayout.LayoutParams wordsLp=new LinearLayout.LayoutParams(0,-2,1);wordsLp.setMargins(Ui.dp(this,14),0,0,0);
        TextView title=Ui.heading(this,film.url.isEmpty()?film.title:Catalog.seriesTitle(film));title.setTextColor(0xffffffff);title.setTextSize(Ui.tv(this)?26:22);words.addView(title);words.addView(Ui.gap(this,8));
        List<String> meta=new ArrayList<>();
        if(!film.year.isEmpty())meta.add(film.year);
        if(!film.category.isEmpty())meta.add(film.category);
        if(!meta.isEmpty())words.addView(Ui.label(this,android.text.TextUtils.join("  ·  ",meta),14,0xdfffffff));
        if(!film.rating.isEmpty()){
            words.addView(Ui.gap(this,8));
            TextView rating=Ui.label(this,"★  "+film.rating,16,0xffffd799);
            rating.setTypeface(null,android.graphics.Typeface.BOLD);words.addView(rating);
        }
        words.addView(Ui.gap(this,14));
        sourceLine=Ui.label(this,routeInfo(film),13,0xe6ffffff);
        sourceLine.setMaxLines(2);sourceLine.setEllipsize(android.text.TextUtils.TruncateAt.END);words.addView(sourceLine);
        LinearLayout actions=Ui.row(this);
        Button play=Ui.primary(this,"立即播放",()->{if(selected.isEmpty())Ui.toast(this,"剧集正在加载，请稍候");else play(0);});actions.addView(play);
        // 初始焦点落在「立即播放」上，不能落在顶栏的返回箭头上 ——
        // 电视上详情页一打开焦点就在第一个可聚焦控件（返回箭头），
        // 用户顺势按一次 OK 就会把详情页直接关掉，看起来就是「点开电影又弹回上一页」。
        favorite=Ui.outline(this,store.favorite(item)?"已收藏":"加入收藏",()->{});favorite.setOnClickListener(v->{store.toggleFavorite(item);favorite.setText(store.favorite(item)?"已收藏":"加入收藏");Ui.toast(this,store.favorite(item)?"已加入收藏":"已取消收藏");});actions.addView(favorite);
        if(Ui.tv(this)){words.addView(Ui.gap(this,14));words.addView(actions);}
        header.addView(words,wordsLp);
        card.addView(header);
        if(!Ui.tv(this)){
            card.addView(Ui.gap(this,16));
            play.setBackground(Ui.control(0xffffffff,0xffe2ebff,24));play.setTextColor(Ui.BRAND);
            android.text.SpannableString cta=new android.text.SpannableString("  立即播放");
            NavIcon glyph=new NavIcon("play",Ui.dp(this,19),Ui.BRAND);
            glyph.setBounds(0,0,Ui.dp(this,19),Ui.dp(this,19));
            cta.setSpan(new android.text.style.ImageSpan(glyph,android.text.style.ImageSpan.ALIGN_BOTTOM),0,1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            play.setText(cta);play.setContentDescription("立即播放");play.setPadding(Ui.dp(this,3),0,Ui.dp(this,3),0);
            play.setLayoutParams(new LinearLayout.LayoutParams(0,Ui.dp(this,46),1.65f));
            LinearLayout.LayoutParams fav=new LinearLayout.LayoutParams(0,Ui.dp(this,46),1);fav.leftMargin=Ui.dp(this,10);
            favorite.setLayoutParams(fav);favorite.setBackground(Ui.control(0x35ffffff,0x66ffffff,24));favorite.setPadding(Ui.dp(this,4),0,Ui.dp(this,4),0);favorite.setTextColor(0xffffffff);
            card.addView(actions);
        }
        body.addView(card);body.addView(Ui.gap(this,14));
        resumeCard=Ui.column(this);body.addView(resumeCard);
        // 电视端：把初始焦点从顶栏的返回箭头挪到「立即播放」
        if(Ui.tv(this))play.post(()->{if(!isFinishing()&&!isDestroyed())play.requestFocus();});
    }
    private void renderSummary(String summary){
        if(summaryCard==null){
            summaryCard=Ui.panel(this);
            TextView heading=Ui.heading(this,"剧情简介");heading.setTextSize(17);summaryCard.addView(heading);
            summaryCard.addView(Ui.gap(this,9));
            synopsis=Ui.label(this,"",15,Ui.MUTED);synopsis.setLineSpacing(Ui.dp(this,5),1);
            synopsis.setTextIsSelectable(true);summaryCard.addView(synopsis,-1,-2);
            body.addView(Ui.gap(this,14));body.addView(summaryCard);
        }
        String clean=android.text.Html.fromHtml(summary.replace("\n","<br>")).toString().trim();
        synopsis.setText(clean);summaryCard.setVisibility(clean.isEmpty()?View.GONE:View.VISIBLE);
    }
    private int resumeCard(){
        if(resumeCard==null)return -1;
        resumeCard.removeAllViews();
        JSONArray history=store.array("history");
        for(int h=0;h<history.length();h++){
            JSONObject row=history.optJSONObject(h);if(row==null)continue;
            Catalog.Item last=Catalog.Item.from(row);
            if(last.live||last.url.isEmpty())continue;
            int at=-1;
            for(int i=0;i<selected.size();i++)if(Rules.sameEpisode(selected.get(i),last)){at=i;break;}
            if(at<0&&!item.year.isEmpty()&&!last.year.isEmpty()&&!item.year.equals(last.year))continue;
            if(at<0&&!Rules.sameEpisode(item,last)&&
                (item.source.isEmpty()||!item.source.equals(last.source)||item.vodId.isEmpty()||!item.vodId.equals(last.vodId)))continue;
            long position=store.position(last.url),duration=row.optLong("duration");
            boolean done=row.optBoolean("finished");
            String episode=Catalog.episodeTitle(last);
            String point=done?"已看完":Library.time(position)+(duration>0?" / "+Library.time(duration):"");
            LinearLayout card=Ui.panel(this);
            card.addView(Ui.label(this,"上次观看  ·  "+(episode.isEmpty()?"":episode+"  ·  ")+point,15,Ui.TEXT));
            card.addView(Ui.gap(this,10));
            final int index=at;
            card.addView(Ui.primary(this,done?"重新观看":position>0?"继续播放":"播放上次观看的剧集",()->{
                if(index>=0&&index<selected.size()&&Rules.sameEpisode(selected.get(index),last))play(index);
                else{
                    String pin=RoutePin.line(store,item);
                    if(!pin.isEmpty()&&(!pin.equals(last.line)||!item.source.equals(last.source)||!item.vodId.equals(last.vodId))){
                        Ui.toast(this,"锁定线路暂无该集，请重新加载或手动选线");return;
                    }
                    preferred(Collections.singletonList(last),0,Collections.emptyList());
                }
            }),-1,-2);
            resumeCard.addView(card);resumeCard.addView(Ui.gap(this,14));return at;
        }
        return -1;
    }
    private void missingPin(Catalog.Item target){
        state.setText("锁定线路已不可用");
        episodeBox.addView(Ui.outline(this,"解除锁定并重新选线",()->{
            RoutePin.save(store,target,false);load();
        }));
    }
    private void fallback(){
        String pin=RoutePin.line(store,item);
        if(!pin.isEmpty()&&(!pin.equals(item.line)||item.url.isEmpty())){missingPin(item);return;}
        if(!item.url.isEmpty()){
            selected=new ArrayList<>(Collections.singletonList(item));
            state.setText("本地记录 · 单集");
            LinearLayout single=Ui.column(this);episodeBox.addView(single);renderEpisodes(single,1);
        }else state.setText("未获取到可播放的剧集");
    }
    /** 详情页内直接列出全部片源，当前所在片源高亮，点选即切换。 */
    private void renderSources(){
        sourceBox=Ui.panel(this);sourceBox.addView(Ui.label(this,"片源 · "+choices.size()+" 个候选",13,Ui.MUTED));sourceBox.addView(Ui.gap(this,8));
        LinearLayout row=Ui.row(this);sourceRow=row;for(int n=0;n<choices.size();n++){final int index=n;Catalog.Item choice=choices.get(n);Button chip=Ui.chipOutline(this,choice.sourceName.isEmpty()?"片源 "+(index+1):choice.sourceName,index==active,()->select(index));row.addView(chip);}
        HorizontalScrollView hscroll=new HorizontalScrollView(this);hscroll.setHorizontalScrollBarEnabled(false);hscroll.setClipToPadding(false);hscroll.addView(row);sourceBox.addView(hscroll);body.addView(sourceBox);body.addView(Ui.gap(this,14));
    }
    /** 切换片源：更新标题行、收藏状态与片源高亮，然后重新加载该源的线路与剧集。 */
    private void select(int index){
        if(index<0||index>=choices.size()||index==active)return;
        if(!RoutePin.line(store,item).isEmpty()){
            UiDialog.confirm(this,"当前线路已锁定","解除锁定后切换片源？","取消","解除并切换",()->{
                RoutePin.save(store,item,false);select(index);
            });return;
        }
        active=index;item=choices.get(index);
        if(sourceLine!=null)sourceLine.setText(routeInfo(item));
        if(favorite!=null)favorite.setText(store.favorite(item)?"已收藏":"加入收藏");
        if(sourceRow!=null)for(int n=0;n<sourceRow.getChildCount();n++)if(sourceRow.getChildAt(n) instanceof Button)((Button)sourceRow.getChildAt(n)).setSelected(n==active);
        load();
    }
    private Collection<List<Catalog.Item>> routeChoices=Collections.emptyList();
    Collection<List<Catalog.Item>> downloadRoutes(){return new ArrayList<>(routeChoices);}
    List<Catalog.Item> downloadSources(){return new ArrayList<>(choices);}
    private void load(){
        routeChoices=Collections.emptyList();
        // 每次切源都开一个新请求，旧请求回来后必须作废 ——
        // 否则慢的旧源会把新源的线路和剧集覆盖掉，用户看到的就是「切了源但线路没变」。
        final int token=++generation;final Catalog.Item target=item;
        episodeBox.removeAllViews();selected=new ArrayList<>();state.setText("加载中…");state.setTextColor(Ui.MUTED);
        renderSummary(target.summary);resumeCard();
        if(target.source.isEmpty()){fallback();return;}
        worker.execute(()->{try{
        if(target.source.isEmpty())throw new IllegalStateException();
        String id=target.vodId;
        if(id.isEmpty()){
            String title=Catalog.seriesTitle(target);
            for(Catalog.Item match:Catalog.search(Net.get(MainActivity.cmsUrl(target.source,"videolist","wd",title)),target.source,target.sourceName)){
                if(Catalog.titleKey(title).equals(Catalog.titleKey(match.title))&&(target.year.isEmpty()||target.year.equals(match.year))){
                    id=match.vodId;break;
                }
            }
            if(id.isEmpty())throw new IllegalStateException();
        }
        String json=Net.get(MainActivity.cmsUrl(target.source,"videolist","ids",id));
        JSONObject metadata=new JSONObject(json).getJSONArray("list").getJSONObject(0);
        String description=metadata.optString("vod_content");
        if(description.trim().isEmpty())description=metadata.optString("vod_blurb");
        final String full=description;
        LinkedHashMap<String,List<Catalog.Item>> routes=Catalog.episodes(json,target.source,target.sourceName);
        runOnUiThread(()->{if(token!=generation||isFinishing()||isDestroyed())return;state.setText("选集");state.setTextColor(Ui.TEXT);routeChoices=routes.values();String[] names=routes.keySet().toArray(new String[0]);
            // 线路选择用胶囊行，不用系统 Spinner：系统下拉是默认蓝白样式，与品牌脱节，遥控器操作也不顺手
            String pin=RoutePin.line(store,target);
            if(!pin.isEmpty()&&!routes.containsKey(pin)){
                missingPin(target);return;
            }
            String initial=!pin.isEmpty()?pin:names.length==0?null:store.object("preferences").optBoolean("smartRoute",true)?new RouteStats(store).best(routes):names[0];
            if(!full.isEmpty()&&android.text.Html.fromHtml(full).toString().trim().length()>=synopsis.length())renderSummary(full);
            if(initial==null){fallback();return;}
            selected=routes.get(initial);
            if(selected.isEmpty()){fallback();return;}
            // 剧集容器要先建好：线路选择器里的按钮要往它里面重画剧集，
            // 如果传 episodeBox 过去，renderEpisodes 会把整个 episodeBox 清空，连线路选择器自己一起抹掉。
            final LinearLayout episodes=Ui.column(this);
            if(names.length>1){LinearLayout pickerRow=Ui.row(this);pickerRow.setGravity(Gravity.START);for(int n=0;n<names.length;n++){final int index=n;String label=names[n]+(Catalog.directRoute(routes.get(names[n]))?" · 直连":"");pickerRow.addView(Ui.chipOutline(this,label,names[n].equals(initial),()->{
                String locked=RoutePin.line(store,target);
                if(!locked.isEmpty()&&!locked.equals(names[index])){
                    UiDialog.confirm(this,"当前线路已锁定","解除锁定后切换线路？","取消","解除并切换",()->{
                        if(token!=generation)return;
                        RoutePin.save(store,target,false);pickerRow.getChildAt(index).performClick();
                    });return;
                }
                for(int k=0;k<pickerRow.getChildCount();k++)if(pickerRow.getChildAt(k) instanceof Button)((Button)pickerRow.getChildAt(k)).setSelected(k==index);selected=routes.get(names[index]);renderEpisodes(episodes,60);}));}HorizontalScrollView picker=new HorizontalScrollView(this);picker.setHorizontalScrollBarEnabled(false);picker.setClipToPadding(false);picker.addView(pickerRow);episodeBox.addView(picker);episodeBox.addView(Ui.gap(this,12));}
            episodeBox.addView(episodes);
            renderEpisodes(episodes,60);
        });
    }catch(Exception e){runOnUiThread(()->{if(token!=generation||isFinishing()||isDestroyed())return;fallback();episodeBox.addView(Ui.outline(this,"重新加载",this::load));});}});}
    private int playbackToken;
    private void preferred(List<Catalog.Item> episodes,int at,List<Catalog.Item> sources){
        int ticket=++playbackToken,route=generation;
        List<Catalog.Item> current=selected;
        if(episodes.get(at).live||!new java.io.File(getFilesDir(),"offline-v1").exists()){
            Playback.open(this,episodes,at,sources);return;
        }
        Offline.completed(this,jobs->{
            if(ticket!=playbackToken||route!=generation||current!=selected)return;
            if(jobs==null){
                UiDialog.confirm(this,"无法读取缓存","是否改为在线播放？","取消","在线播放",
                    ()->Playback.open(this,episodes,at,sources));return;
            }
            if(!Playback.openCompleted(this,episodes,at,jobs))Playback.open(this,episodes,at,sources);
        });
    }
    private void play(int at){play(at,false);}
    private void play(int at,boolean online){for(Catalog.Item episode:selected){episode.source=item.source;episode.sourceName=item.sourceName;episode.poster=item.poster;if(episode.vodId.isEmpty())episode.vodId=item.vodId;}
        if(online){playbackToken++;Playback.open(this,selected,at,choices);}
        else preferred(selected,at,choices);
    }
    private void renderEpisodes(LinearLayout episodes,int limit){
        int keep=scroll!=null?scroll.getScrollY():0;
        episodes.removeAllViews();if(selected.isEmpty())return;
        int resumeAt=Math.max(0,resumeCard());
        episodes.addView(Ui.gap(this,12));
        boolean hasCache=new java.io.File(getFilesDir(),"offline-v1").exists();
        if(hasCache)episodes.addView(Ui.label(this,"优先播放已缓存剧集 · 长按选集使用在线列表",12,Ui.MUTED));
        int columns=Ui.tv(this)?8:Math.max(3,Math.min(10,(getResources().getConfiguration().screenWidthDp-52)/80));LinearLayout row=null;int shown=Math.min(limit,selected.size());
        for(int n=0;n<shown;n++){if(n%columns==0){row=Ui.row(this);row.setGravity(Gravity.START);episodes.addView(row);}final int index=n;String name=selected.get(n).title;int split=name.indexOf(" · ");if(split>=0)name=name.substring(split+3);
            // 当前集始终高亮：没看过的新片就是第 1 集，看过则高亮到续播的那一集。
            // 之前只在「有观看进度」时才高亮，结果新片打开时一集都不选中，
            // 用户既不知道当前是哪一集，也分不清按钮到底能不能点。
            Button b=Ui.chipSolid(this,name,n==resumeAt,()->play(index));b.setSingleLine(true);b.setPadding(Ui.dp(this,3),0,Ui.dp(this,3),0);
            if(hasCache)b.setOnLongClickListener(v->{play(index,true);return true;});
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,Ui.dp(this,48),1);lp.setMargins(Ui.dp(this,3),Ui.dp(this,3),Ui.dp(this,3),Ui.dp(this,3));row.addView(b,lp);}
        if(row!=null&&shown%columns!=0)for(int n=shown%columns;n<columns;n++)row.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        if(shown<selected.size())episodes.addView(Ui.outline(this,"显示更多剧集（"+shown+" / "+selected.size()+"）",()->renderEpisodes(episodes,limit+60)));
        // 重建剧集区后把滚动位置放回去，展开更多剧集时页面不会跳回顶部
        if(scroll!=null)scroll.post(()->scroll.scrollTo(0,keep));
    }
    /** 回首页：与播放页一致，复用栈里的主界面实例，不重建（重建会丢掉当前浏览位置） */
    private void goHome(){Intent intent=new Intent(this,MainActivity.class);intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);startActivity(intent);finish();}
    // 从播放页返回时保留滚动位置，别把用户丢回详情页顶部
    @Override protected void onPause(){playbackToken++;if(scroll!=null)savedScroll=scroll.getScrollY();super.onPause();}
    @Override protected void onResume(){
        super.onResume();if(item==null)return;
        Catalog.Item pinned=RoutePin.preferred(store,choices,item);
        if(pinned!=null&&(!pinned.source.equals(item.source)||!pinned.vodId.equals(item.vodId))){
            int at=match(pinned);if(at>=0)select(at);
        }else if(pinned!=null&&!selected.isEmpty()&&!RoutePin.line(store,pinned).equals(selected.get(0).line)){
            load();
        }
        resumeCard();restoreScroll();
    }
    /**
     * 恢复滚动位置。
     *
     * 必须在内容测量完成之后才能 scrollTo：内容还没排版时 ScrollView 的可滚动高度是 0，
     * 直接 scrollTo 会被夹回 0，位置就丢了。这里等一次全局布局再恢复。
     */
    private void restoreScroll(){
        if(scroll==null||savedScroll<=0)return;
        final android.view.ViewTreeObserver observer=scroll.getViewTreeObserver();
        if(!observer.isAlive())return;
        observer.addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener(){
            @Override public void onGlobalLayout(){android.view.ViewTreeObserver v=scroll.getViewTreeObserver();if(v.isAlive())v.removeOnGlobalLayoutListener(this);if(scroll!=null)scroll.scrollTo(0,savedScroll);}
        });
    }
    @Override protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
}
