package com.wangshaojie.libretv;

import android.app.*;
import android.content.*;
import android.content.pm.ActivityInfo;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.io.*;

@androidx.media3.common.util.UnstableApi
public final class MainActivity extends Activity {
    private Store store;
    private LinearLayout content;
    private TextView status,emptyTitle,emptyHint;
    private AbsListView list;
    private boolean gridPressed;
    private EditText query;
    private LinearLayout sourceRow,groupRow;
    private int liveSourceIndex=0;
    private final ExecutorService workers=Executors.newFixedThreadPool(5);
    private final List<Catalog.Item> items=new ArrayList<>(),shown=new ArrayList<>();
    private List<JSONObject> liveSources=new ArrayList<>();
    private int generation=0;
    private String page="live",group="全部分组";
    private Button backButton;
    /** 顶栏：一级页面整条隐藏，二级页面才出现（返回按钮 + 页面名） */
    private LinearLayout headerView;
    private TextView pageTitle;
    private final Map<String,Button> navigation=new LinkedHashMap<>();
    private final List<Future<?>> tasks=new ArrayList<>();
    private final Map<String,List<Catalog.Item>> grouped=new LinkedHashMap<>();
    private JSONObject channelHealth=new JSONObject();
    private boolean onlyAvailable;
    private String catalogType="movie",catalogTag="热门";
    private int catalogOffset,restoreLiveIndex=-1;
    /** 片单自动续页：正在加载下一页 / 已经到底了（避免反复空转） */
    private boolean catalogLoading,catalogDone;
    private String restoreGroup="";

    // ---- 返回栈与位置保持 ----
    /**
     * 返回栈：只存一级页面（首页 / 点播 / 直播 / 我的）。
     * 二级页面（发现片单 / 收藏 / 观看记录 / 源管理）进入时压栈，
     * 返回时弹栈回到原来那一页，而不是一律回首页。
     */
    private final ArrayDeque<String> backStack=new ArrayDeque<>();
    /** 每个页面的视觉快照：滚动位置、搜索词、焦点落在哪张卡片上 */
    private final Map<String,Snapshot> snapshots=new HashMap<>();
    /** 当前页的主滚动容器（首页 / 我的页） */
    private ScrollView mainScroll;
    /** section 标题与容器的关系（原来用 setTag 存的，和滚动快照的 tag 冲突） */
    private final Map<LinearLayout,TextView> sectionTitles=new IdentityHashMap<>();
    /** 从返回栈恢复页面时抑制再次压栈 */
    private boolean restoring;
    /** 初始焦点是否已经放到左侧导航（只做一次，避免从详情页返回时抢走恢复好的焦点） */
    private boolean focusInitialized;

    private static final class Snapshot {
        int scrollY,listPosition,listTop;
        String term,focusKey;
        final Map<String,Integer> hScroll=new HashMap<>();
    }

    @Override public void onCreate(Bundle b){
        super.onCreate(b);store=new Store(this);Ui.palette(this,store.object("preferences"));if(Ui.tv(this))setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        boolean tv=Ui.tv(this);LinearLayout root=new LinearLayout(this);root.setOrientation(tv?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);Ui.inset(this,root);
        if(Ui.space){cosmos=new OrbitArt(getResources(),workers);root.setBackground(cosmos);}
        // 侧边栏：白卡片浮在暖白页面底上（扁平化后无描边无投影，靠底色差异分层）
        LinearLayout navWrap=tv?Ui.column(this):Ui.row(this);
        LinearLayout nav=tv?Ui.column(this):Ui.row(this);
        nav.setBackground(Ui.shape(Ui.SURFACE,Ui.LINE,20));Ui.padding(nav,tv?16:0);if(!tv){nav.setBackgroundColor(Ui.SURFACE);navWrap.setElevation(Ui.dp(this,3));if(wide())nav.setPadding(d(120),0,d(120),0);}
        if(tv){
            LinearLayout brand=Ui.row(this);
            ImageView mark=new ImageView(this);mark.setImageResource(R.drawable.xiaoxing);mark.setBackground(Ui.circle(0xff172760));
            brand.addView(mark,new LinearLayout.LayoutParams(Ui.dp(this,38),Ui.dp(this,38)));
            TextView word=Ui.label(this,"影小星",17,Ui.TEXT);word.setTypeface(null,android.graphics.Typeface.BOLD);word.setPadding(Ui.dp(this,10),0,0,0);
            brand.addView(word);
            nav.addView(brand);nav.addView(Ui.gap(this,6));nav.addView(Ui.label(this,"发现你的下一部好片",11,Ui.MUTED));nav.addView(Ui.gap(this,22));
        }
        String[] names={"首页","电视直播","我的"};String[] keys={"home","live","my"};Runnable[] actions={this::home,this::live,this::mine};
        for(int n=0;n<names.length;n++){final int at=n;Button button=Ui.navigation(this,names[n],keys[n],()->{backStack.clear();actions[at].run();});navigation.put(keys[n],button);if(tv){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,Ui.dp(this,52));lp.setMargins(0,0,0,Ui.dp(this,10));nav.addView(button,lp);}else {
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,d(52),1);lp.setMargins(d(8),0,d(8),0);
            nav.addView(button,lp);
        }}
        if(tv){nav.addView(new View(this),new LinearLayout.LayoutParams(1,0,1));nav.addView(Ui.label(this,"影小星 · "+BuildConfig.VERSION_NAME,11,Ui.FAINT));}
        if(tv){LinearLayout.LayoutParams wrapLp=new LinearLayout.LayoutParams(Ui.dp(this,178),-1);wrapLp.setMargins(Ui.dp(this,16),Ui.dp(this,16),0,Ui.dp(this,16));navWrap.addView(nav,new LinearLayout.LayoutParams(-1,-1));root.addView(navWrap,wrapLp);}
        else navWrap.addView(nav,new LinearLayout.LayoutParams(-1,-1));
        LinearLayout main=Ui.column(this);main.setPadding(Ui.dp(this,tv?28:16),Ui.dp(this,tv?16:6),Ui.dp(this,tv?28:16),0);LinearLayout header=Ui.row(this);
        headerView=header;
        // 二级页面在顶栏左侧给出返回入口：电视遥控器之外的路径也要能回上一级
        backButton=Ui.icon(this,"back","返回上一页",this::goBack);backButton.setVisibility(View.GONE);header.addView(backButton);
        pageTitle=Ui.heading(this,"");pageTitle.setGravity(Gravity.CENTER_VERTICAL);header.addView(pageTitle,new LinearLayout.LayoutParams(0,Ui.dp(this,52),1));main.addView(header);
        content=Ui.column(this);main.addView(content,new LinearLayout.LayoutParams(-1,0,1));status=Ui.label(this,"",12,Ui.MUTED);status.setMaxLines(2);status.setPadding(0,Ui.dp(this,6),0,Ui.dp(this,8));main.addView(status);
        root.addView(main,tv?new LinearLayout.LayoutParams(0,-1,1):new LinearLayout.LayoutParams(-1,0,1));
        // 手机端导航在底部，电视端在左侧
        if(!tv)root.addView(navWrap,new LinearLayout.LayoutParams(-1,Ui.dp(this,66)));setContentView(root);channelHealth=store.object("channel-health");restorePage(b);Offline.recover(this);
        if(!tv){root.setFocusableInTouchMode(true);root.requestFocus();}

        // 上一次启动异常退出的话，把崩溃现场摆出来：
        // 手机端往往连不上 adb，拿不到 logcat，用户光说「闪退了」没法定位，
        // 让他截图这一屏就够了。
        String crash=LibreTvApplication.pendingCrash(this);
        if(!crash.isEmpty())root.post(()->{
            try{
                LinearLayout box=Ui.column(this);
                box.addView(Ui.label(this,"上次启动时应用异常退出，以下是崩溃现场：",14,Ui.TEXT));
                box.addView(Ui.gap(this,10));
                box.addView(Ui.label(this,crash,11,Ui.MUTED));
                UiDialog.custom(this,"异常记录",box,null,null);
            }catch(Exception ignored){}
        });
    }
    private boolean current(int token){return generation==token&&!isFinishing()&&!isDestroyed();}

    // ================= 页面栈与快照 =================

    /** 记录当前页面的视觉状态：滚动位置、搜索词、焦点位置 */
    private void saveSnapshot(){
        if(page==null||page.isEmpty())return;
        Snapshot s=snapshots.get(page);if(s==null){s=new Snapshot();snapshots.put(page,s);}
        s.scrollY=mainScroll==null?0:mainScroll.getScrollY();
        s.listPosition=list==null?-1:list.getFirstVisiblePosition();
        s.listTop=list==null?0:list.getTop();
        s.term=query==null?"":query.getText().toString();
        s.focusKey=focusedKey();
        s.hScroll.clear();
        collectScroll(content,s.hScroll);
    }
    /** 重建页面后把视觉状态还原回去 —— 用户返回时看到的还是刚才那一屏 */
    private void restoreSnapshot(){
        Snapshot s=snapshots.get(page);if(s==null)return;
        if(!page.equals("home")&&query!=null&&s.term!=null&&!s.term.isEmpty()&&query.getText().length()==0)query.setText(s.term);
        if(mainScroll!=null&&s.scrollY>0)mainScroll.post(()->mainScroll.scrollTo(0,s.scrollY));
        if(list!=null&&s.listPosition>=0)list.post(()->list.setSelectionFromTop(s.listPosition,s.listTop));
        for(Map.Entry<String,Integer> e:s.hScroll.entrySet()){
            int x=e.getValue();if(x<=0)continue;
            View target=findByTag(content,e.getKey());
            if(target instanceof HorizontalScrollView)((HorizontalScrollView)target).post(()->((HorizontalScrollView)target).scrollTo(x,0));
        }
        if(s.focusKey!=null&&s.focusKey.length()>0)content.post(()->{View v=findByDesc(content,s.focusKey);if(v!=null)v.requestFocus();});
    }
    private String focusedKey(){
        View f=getWindow().getDecorView().findFocus();
        if(f==null||f.getContentDescription()==null)return null;
        String d=f.getContentDescription().toString();
        return d.length()==0?null:d;
    }
    private void collectScroll(View v,Map<String,Integer> out){
        if(v instanceof HorizontalScrollView&&v.getTag() instanceof String){Object t=v.getTag();out.put((String)t,((HorizontalScrollView)v).getScrollX());}
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int n=0;n<g.getChildCount();n++)collectScroll(g.getChildAt(n),out);}
    }
    private View findByTag(View v,String tag){
        if(tag.equals(v.getTag()))return v;
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int n=0;n<g.getChildCount();n++){View r=findByTag(g.getChildAt(n),tag);if(r!=null)return r;}}
        return null;
    }
    private View findByDesc(View v,String desc){
        if(desc.equals(v.getContentDescription())&&v.isFocusable())return v;
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int n=0;n<g.getChildCount();n++){View r=findByDesc(g.getChildAt(n),desc);if(r!=null)return r;}}
        return null;
    }
    /** 二级页面才压栈：一级页面之间切换是平移，不是「进入下一层」 */
    private void pushBack(){if(restoring)return;if(page==null||page.isEmpty())return;if(!isPrimary(page)&&!page.equals("settings"))return;if(!page.equals(backStack.peek()))backStack.push(page);}
    private static boolean isPrimary(String key){return key.equals("home")||key.equals("live")||key.equals("my");}
    /** 按栈回到指定页面 */
    private void goTo(String key){
        restoring=true;
        try{
            if(key.equals("home")||key.equals("vod"))home();else if(key.equals("settings"))settings();else if(key.equals("live"))live();else if(key.equals("my"))mine();
            else if(key.startsWith("catalog:")){String rest=key.substring(8);int cut=rest.indexOf(':');String type=cut<0?rest:rest.substring(0,cut);String tag=cut<0?"热门":rest.substring(cut+1);browse(type,tag);}
            else if(key.equals("favorites"))saved("favorites");else if(key.equals("history"))saved("history");else if(key.equals("sources"))sources();
        }finally{restoring=false;}
    }
    /** 顶栏返回按钮：先按栈回上一级，栈空才回首页 */
    private void goBack(){
        if(cancelPicking())return;
        if(!backStack.isEmpty()){String target=backStack.pop();goTo(target);return;}
        if(page.equals("settings")){mine();return;}if(!page.equals("home")){goTo("home");return;}
    }

    // ================= 页面 =================

    private ScrollView recentSearch;
    private Future<?> suggesting;
    private LinearLayout hints;
    private EditText suggestionInput;
    private Runnable deferred;
    private void cancelHints(){
        if(suggestionInput!=null&&deferred!=null)suggestionInput.removeCallbacks(deferred);
        if(suggesting!=null)suggesting.cancel(true);
        suggestionInput=null;deferred=null;
    }
    private void suggest(){
        cancelHints();
        if(recentSearch==null||query==null||!page.equals("home"))return;
        hints.removeAllViews();
        String term=query.getText().toString().trim();
        if(term.isEmpty())return;
        int token=generation;
        LinearLayout target=hints;
        suggestionInput=query;
        List<String> recent=new ArrayList<>(sessionTitles);
        deferred=()->suggesting=workers.submit(()->{
            List<String> names=SearchTools.suggest(store,term,recent);
            if(Thread.currentThread().isInterrupted())return;
            runOnUiThread(()->{
                if(!current(token)||target!=hints||recentSearch==null||query==null||!term.equals(query.getText().toString().trim()))return;
                target.removeAllViews();
                if(names.isEmpty())return;
                target.addView(Ui.heading(this,"本机建议"));
                for(String name:names){
                    TextView option=Ui.label(this,name,15,Ui.TEXT);option.setSingleLine(true);
                    option.setEllipsize(android.text.TextUtils.TruncateAt.END);option.setGravity(Gravity.CENTER_VERTICAL);
                    option.setBackground(Ui.control(0,Ui.ACCENT_SOFT,12));option.setPadding(d(12),0,d(12),0);
                    option.setOnClickListener(v->namedSearch(name));Ui.focusable(option,this);
                    target.addView(option,new LinearLayout.LayoutParams(-1,d(44)));
                }
                target.addView(Ui.gap(this,12));recentSearch.scrollTo(0,0);
            });
        });
        query.postDelayed(deferred,180);
    }
    private void showSearches(){
        if(!page.equals("home")||query==null||mainScroll==null)return;
        if(recentSearch!=null)content.removeView(recentSearch);
        mainScroll.setVisibility(View.GONE);
        LinearLayout body=Ui.column(this);recentSearch=Ui.scroll(this,body);
        content.addView(recentSearch,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout head=Ui.row(this);
        hints=Ui.column(this);body.addView(hints);suggest();
        head.addView(Ui.heading(this,"搜索记录"),new LinearLayout.LayoutParams(0,-2,1));
        JSONArray records=store.array("searches");
        if(records.length()>0)head.addView(Ui.link(this,"全部清理",()->UiDialog.confirm(this,
            "清空全部搜索记录？","将删除本机保存的搜索词。","取消","清空",()->{
                sessionTitles.clear();store.clearSearchHistory();query.setText("");showSearches();
            })));
        head.addView(Ui.link(this,"收起",this::closeSearches));body.addView(head);
        if(records.length()==0)body.addView(Ui.label(this,"暂无搜索记录",14,Ui.MUTED));
        for(int i=0;i<records.length();i++){
            String word=records.optString(i);if(word.isEmpty())continue;
            LinearLayout row=Ui.row(this);row.setBackground(Ui.shape(Ui.CARD,0,16));row.setPadding(d(14),0,0,0);
            ImageView clock=new ImageView(this);clock.setImageDrawable(new NavIcon("history",d(18),Ui.FAINT));row.addView(clock);
            TextView text=Ui.label(this,word,15,Ui.TEXT);text.setSingleLine(true);text.setEllipsize(android.text.TextUtils.TruncateAt.END);
            text.setGravity(Gravity.CENTER_VERTICAL);text.setBackground(Ui.control(0,Ui.ACCENT_SOFT,12));text.setPadding(d(12),0,d(10),0);
            text.setOnClickListener(v->namedSearch(word));Ui.focusable(text,this);
            row.addView(text,new LinearLayout.LayoutParams(0,d(46),1));
            row.addView(Ui.icon(this,"close","删除搜索记录："+word,()->{
                sessionTitles.clear();store.removeSearchHistory(word);if(word.contentEquals(query.getText()))query.setText("");showSearches();
            }));
            body.addView(row);body.addView(Ui.gap(this,8));
        }
    }
    private boolean closeSearches(){
        if(recentSearch==null)return false;
        cancelHints();content.removeView(recentSearch);recentSearch=null;mainScroll.setVisibility(View.VISIBLE);
        ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(query.getWindowToken(),0);
        query.clearFocus();return true;
    }
    private void bindSearchHistory(){
        query.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(android.text.Editable s){suggest();}
        });
        query.setOnClickListener(v->{if(recentSearch==null)showSearches();});
        query.setOnFocusChangeListener((v,on)->{if(on&&recentSearch==null)showSearches();});
    }
    private LinearLayout ranking;
    
    private LinearLayout chart(String title,Runnable all){
        LinearLayout box=Ui.column(this);Ui.padding(box,15);
        box.setBackground(Ui.shape(Ui.CARD,Ui.LINE,18));
        LinearLayout header=Ui.row(this);
        header.addView(Ui.heading(this,title),new LinearLayout.LayoutParams(0,-2,1));
        Button more=Ui.link(this,"全部  ›",all);
        more.setTextColor(Ui.MUTED);header.addView(more);box.addView(header);
        return box;
    }
    private void rankRows(LinearLayout parent,List<Catalog.Item> films,int limit){
        while(parent.getChildCount()>1)parent.removeViewAt(1);
        if(films.isEmpty()){
            TextView info=Ui.label(this,"暂无榜单，点击全部浏览片单",14,Ui.MUTED);
            info.setPadding(0,d(18),0,0);parent.addView(info);
        }
        for(int i=0;i<Math.min(films.size(),limit);i++){
            Catalog.Item film=films.get(i);
            LinearLayout row=Ui.row(this);row.setBackground(Ui.shape(0,0));row.setClickable(true);
            row.setOnClickListener(v->open(film));row.setContentDescription(film.title);
            TextView number=Ui.label(this,""+(i+1),17,i<3?new int[]{0xffed525c,0xfff48632,0xffd39b2b}[i]:Ui.FAINT);
            number.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD_ITALIC);
            row.addView(number,new LinearLayout.LayoutParams(d(30),-2));
            TextView name=Ui.label(this,film.title,15,Ui.TEXT);name.setMaxLines(2);Ui.filmTitle(name,film.title);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            String meta=film.rating.isEmpty()?film.year:film.rating+" 分";
            row.addView(Ui.label(this,meta,13,Ui.MUTED));
            row.setMinimumHeight(d(49));parent.addView(row,new LinearLayout.LayoutParams(-1,-2));
        }
    }
    private int d(int value){return Ui.dp(this,value);}
    private long homeCount;
    private long lastViewed(){
        JSONObject top=store.array("history").optJSONObject(0);
        return top==null?0:top.optLong("watchedAt");
    }
    private void home(){
        homeCount=lastViewed();
        if(Ui.tv(this)){tvHome();return;}
        reset("home");
        LinearLayout top=Ui.row(this);
        ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.xiaoxing);logo.setBackground(Ui.circle(0xff172760));logo.setContentDescription("影小星");
        top.addView(logo,new LinearLayout.LayoutParams(d(36),d(36)));
        TextView brand=Ui.heading(this,"影小星");brand.setTextSize(wide()?22:18);brand.setSingleLine(true);brand.setPadding(d(4),0,d(14),0);
        if(getResources().getConfiguration().screenWidthDp>=355)top.addView(brand);
        else top.addView(new View(this),new LinearLayout.LayoutParams(d(10),1));
        query=Ui.input(this,"搜电影、剧集");query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        LinearLayout search=Ui.row(this);search.setBackground(Ui.shape(Ui.SURFACE,Ui.LINE,24));
        if(wide())top.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        ImageButton submit=new ImageButton(this);submit.setBackground(null);
        submit.setImageDrawable(new NavIcon("vod",d(19),Ui.MUTED));
        submit.setContentDescription("搜索");submit.setPadding(d(6),0,0,0);
        submit.setOnClickListener(v->{
            String term=query.getText().toString().trim();if(term.isEmpty())showSearches();else namedSearch(term);
        });
        search.addView(submit,new LinearLayout.LayoutParams(d(38),-1));
        query.setTextSize(14);query.setBackground(null);query.setPadding(0,0,d(8),0);
        query.setOnEditorActionListener((view,id,e)->{
            if(id!=EditorInfo.IME_ACTION_SEARCH)return false;
            String term=view.getText().toString().trim();if(!term.isEmpty())namedSearch(term);else showSearches();return true;
        });
        search.addView(query,new LinearLayout.LayoutParams(0,-1,1));
        top.addView(search,wide()?new LinearLayout.LayoutParams(d(335),d(44)):new LinearLayout.LayoutParams(0,d(42),1));
        ImageButton historyButton=new ImageButton(this);
        historyButton.setImageDrawable(new NavIcon("history",d(23),Ui.TEXT));
        historyButton.setBackground(null);historyButton.setContentDescription("观看记录");
        historyButton.setOnClickListener(v->saved("history"));historyButton.setPadding(d(10),0,0,0);
        top.addView(historyButton,new LinearLayout.LayoutParams(d(40),d(46)));
        content.addView(top,new LinearLayout.LayoutParams(-1,d(57)));
        LinearLayout body=Ui.column(this);mainScroll=Ui.scroll(this,body);
        content.addView(mainScroll,new LinearLayout.LayoutParams(-1,0,1));
        bindSearchHistory();
        HorizontalScrollView rail=new HorizontalScrollView(this);rail.setHorizontalScrollBarEnabled(false);
        LinearLayout nav=Ui.row(this);
        String[] labels={"推荐","电影","剧集","动漫","综艺","高分","纪录片"};
        String[] tags={"","热门","热门","动画","综艺","高分","纪录片"};
        for(int i=0;i<labels.length;i++){
            final int n=i;LinearLayout tab=Ui.column(this);tab.setGravity(Gravity.CENTER);
            TextView name=Ui.label(this,labels[i],i==0?19:15,i==0?Ui.ACCENT_DEEP:Ui.MUTED);
            name.setGravity(Gravity.CENTER);if(i==0)name.setTypeface(null,android.graphics.Typeface.BOLD);
            tab.addView(name,new LinearLayout.LayoutParams(-2,d(35)));
            View line=new View(this);if(i==0)line.setBackground(Ui.pill(this,Ui.ACCENT));
            tab.addView(line,new LinearLayout.LayoutParams(d(19),d(4)));
            tab.setOnClickListener(v->{if(n==0)mainScroll.smoothScrollTo(0,0);else browse(n==2||n==4||n==6?"tv":"movie",tags[n]);});
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,d(46));lp.rightMargin=d(wide()?36:17);nav.addView(tab,lp);
        }
        rail.addView(nav);body.addView(rail);
        List<Catalog.Item> history=Library.historyOnly(store).heads();
        if(!history.isEmpty()){
            LinearLayout recent=section(body,"继续观看",()->saved("history"));
            posterRow(recent,"recent",history.subList(0,Math.min(8,history.size())));
        }
        int token=generation;
        if(wide())ranking=chart("剧集热榜",()->browse("tv","热门"));
        homeSection(body,"热门电影","movie",token);
        homeSection(body,"热播剧集","tv",token);
        if(ranking!=null){body.addView(Ui.gap(this,20));body.addView(ranking);}
        body.addView(Ui.gap(this,26));
    }
    private void tvHome(){
        reset("home");searchBox("搜索电影、剧集",()->{String term=query.getText().toString().trim();if(!term.isEmpty())namedSearch(term);});
        LinearLayout body=Ui.column(this);mainScroll=Ui.scroll(this,body);content.addView(mainScroll,new LinearLayout.LayoutParams(-1,0,1));
        bindSearchHistory();
        quickLinks(body);List<Catalog.Item> history=Library.historyOnly(store).heads();if(!history.isEmpty()){LinearLayout recent=section(body,"最近观看",()->saved("history"));posterRow(recent,"recent",history.subList(0,Math.min(8,history.size())));}
        int token=generation;homeSection(body,"热门电影","movie",token);homeSection(body,"热播剧集","tv",token);body.addView(Ui.gap(this,20));status.setText("热门推荐 · 点击海报查找片源");
    }
    private LinearLayout section(LinearLayout parent,String name,Runnable more){parent.addView(Ui.gap(this,10));LinearLayout head=Ui.row(this);head.addView(Ui.sectionTitle(this,name),new LinearLayout.LayoutParams(0,-2,1));Button link=Ui.link(this,"全部",more);link.setTextColor(Ui.MUTED);
        NavIcon arrow=new NavIcon("chevron",d(16),Ui.MUTED);arrow.setBounds(0,0,d(16),d(16));
        link.setCompoundDrawables(null,null,arrow,null);link.setPadding(d(10),0,0,0);
        head.addView(link);parent.addView(head);LinearLayout box=Ui.column(this);sectionTitles.put(box,(TextView)head.getChildAt(0));parent.addView(box);return box;}
    private void posterRow(LinearLayout box,String key,List<Catalog.Item> cards){box.removeAllViews();
        if(!Ui.tv(this)&&!key.equals("recent")){
            int available=getResources().getConfiguration().screenWidthDp-32;
            int cols=Math.max(3,Math.min(8,(available+12)/132));
            int cardWidth=(available-(cols-1)*10)/cols;
            LinearLayout line=null;
            int limit=Math.min(cols*(wide()?1:2),cards.size());
            for(int i=0;i<limit;i++){
                if(i%cols==0){line=Ui.row(this);line.setGravity(Gravity.TOP);box.addView(Ui.gap(this,i==0?5:12));box.addView(line);}
                Catalog.Item card=cards.get(i);
                View poster=Ui.poster(this,card,cardWidth,()->open(card));
                if(card.remarks.isEmpty()&&(card.category.isEmpty()||card.category.equals("电影")||card.category.equals("剧集")))
                    ((LinearLayout)poster).getChildAt(2).setVisibility(View.GONE);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
                if(i%cols>0)lp.leftMargin=d(10);line.addView(poster,lp);
            }
            if(line!=null)while(line.getChildCount()<cols){
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,1,1);lp.leftMargin=d(10);line.addView(new View(this),lp);
            }
            return;
        }
        HorizontalScrollView scroll=new HorizontalScrollView(this);scroll.setHorizontalScrollBarEnabled(false);scroll.setClipToPadding(false);scroll.setTag("h:"+key);LinearLayout row=Ui.row(this);row.setPadding(Ui.dp(this,3),Ui.dp(this,8),Ui.dp(this,3),Ui.dp(this,8));int width=Ui.tv(this)?128:wide()?146:104;for(Catalog.Item item:cards){View card=Ui.poster(this,item,width,()->open(item));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(Ui.dp(this,width),-2);lp.setMargins(0,0,Ui.dp(this,10),0);row.addView(card,lp);}scroll.addView(row);box.addView(scroll);}
    private void homeSection(LinearLayout body,String name,String type,int token){LinearLayout box=section(body,name,()->browse(type,"热门"));List<Catalog.Item> cached=store.cached(Discover.key(type,"热门"));if(ranking!=null&&type.equals("tv"))rankRows(ranking,cached,5);if(!cached.isEmpty())posterRow(box,name,cached.subList(0,Math.min(12,cached.size())));else{LinearLayout skeleton=Ui.row(this);for(int n=0;n<3;n++){View placeholder=new View(this);placeholder.setBackground(Ui.shape(Ui.CHIP,0));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,Ui.dp(this,160),1);lp.setMargins(Ui.dp(this,3),Ui.dp(this,8),Ui.dp(this,3),0);skeleton.addView(placeholder,lp);}box.addView(skeleton);}
        tasks.add(workers.submit(()->{try{List<Catalog.Item> cards=Discover.load(store,type,"热门",0);runOnUiThread(()->{if(!current(token))return;
        if(ranking!=null&&type.equals("tv")){
            if(!cards.isEmpty()&&!cards.get(0).source.isEmpty())((TextView)((LinearLayout)ranking.getChildAt(0)).getChildAt(0)).setText("剧集更新");
            rankRows(ranking,cards,5);
        }posterRow(box,name,cards.subList(0,Math.min(12,cards.size())));TextView titleView=sectionTitles.get(box);if(titleView!=null)titleView.setText(!cards.isEmpty()&&!cards.get(0).source.isEmpty()?(type.equals("tv")?"剧集 · 最近更新":"电影 · 最近更新"):name);});}catch(Exception e){runOnUiThread(()->{if(!current(token)||!cached.isEmpty())return;box.removeAllViews();box.addView(Ui.label(this,"片单暂未加载成功，仍可直接搜索影片",14,Ui.MUTED));box.addView(Ui.soft(this,"重新加载",this::home));});}}));
    }
    private void browse(String type,String tag){pushBack();reset("catalog:"+type);catalogType=type;catalogTag=tag;catalogOffset=0;content.addView(Ui.heading(this,type.equals("movie")?"发现电影":"发现剧集"));LinearLayout tabs=Ui.row(this);String[] tags=type.equals("movie")?new String[]{"热门","最新","经典","高分","华语","欧美","动画"}:new String[]{"热门","国产剧","美剧","韩剧","日剧","综艺","纪录片"};for(String value:tags){Button b=Ui.chipOutline(this,value,tag.equals(value),()->browse(type,value));tabs.addView(b);}HorizontalScrollView categories=new HorizontalScrollView(this);categories.setHorizontalScrollBarEnabled(false);categories.setTag("h:catalog");categories.addView(tabs);content.addView(categories);createGrid();catalogDone=false;catalogLoading=false;loadCatalog(false);}
    private void loadCatalog(boolean more){
        // 自动续页：同一时间只跑一个请求；已经到底就不再空转（避免每次移动选中项都白打一次）
        if(more&&(catalogLoading||catalogDone))return;
        if(more)catalogLoading=true;
        final int token=generation;final int offset=more?catalogOffset+24:0;status.setText(more?"正在加载更多…":"正在加载"+catalogTag+"片单…");tasks.add(workers.submit(()->{try{List<Catalog.Item> cards=Discover.load(store,catalogType,catalogTag,offset);runOnUiThread(()->{if(!current(token)){catalogLoading=false;return;}if(!more)shown.clear();Set<String> known=new HashSet<>();for(Catalog.Item i:shown)known.add(Catalog.titleKey(i.title));int added=0;for(Catalog.Item i:cards)if(known.add(Catalog.titleKey(i.title))){shown.add(i);added++;}catalogOffset=offset;catalogLoading=false;if(added==0)catalogDone=true;refresh();focusGrid();status.setText(added==0?"已经到底了":!shown.isEmpty()&&!shown.get(0).source.isEmpty()?"片源最近更新 · 不按分类或排名":"共 "+shown.size()+" 部 · 点击海报查找片源 · 到底自动加载");});}catch(Exception e){runOnUiThread(()->{catalogLoading=false;if(current(token))status.setText("片单暂不可用，可重试或使用点播搜索");});}}));}
    private static final String[] THEMES={"跟随系统","浅色","深色"};
    private void setPref(String key,Object value){
        JSONObject prefs=store.object("preferences");
        try{prefs.put(key,value);store.putObject("preferences",prefs);}
        catch(Exception e){Ui.message(this,"设置保存失败");}
    }
    private void appearance(int mode,int tone){
        LinearLayout content=Ui.column(this);
        int[] choice={mode,tone};
        for(int group=0;group<2;group++){
            final int g=group;
            String[] names=group==0?new String[]{"系统","日间","夜间"}:Ui.TONES;
            int columns=group==0?3:2;
            content.addView(Ui.label(this,group==0?"明暗模式":"主题色",13,Ui.MUTED));
            Button[] buttons=new Button[names.length];
            LinearLayout row=null;
            for(int pos=0;pos<names.length;pos++){
                final int i=group==0?pos:pos==0?Ui.STAR:pos-1;
                final int at=i;
                if(i%columns==0){row=Ui.row(this);content.addView(Ui.gap(this,8));content.addView(row);}
                Button b=Ui.button(this,names[i],()->{
                    choice[g]=at;
                    for(int j=0;j<buttons.length;j++)buttons[j].setSelected(j==at);
                });
                buttons[i]=b;b.setTextSize(14);b.setPadding(d(6),0,d(6),0);
                if(group==1){
                    android.graphics.drawable.GradientDrawable dot=Ui.circle(Ui.INKS[i][Ui.night?3:0]);
                    dot.setBounds(0,0,d(14),d(14));b.setPadding(d(12),0,d(12),0);b.setCompoundDrawables(dot,null,null,null);
                }
                android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();
                states.addState(new int[]{android.R.attr.state_focused},Ui.shape(Ui.CHIP,Ui.ACCENT));
                states.addState(new int[]{android.R.attr.state_selected},Ui.shape(Ui.ACCENT_SOFT,Ui.ACCENT));
                states.addState(new int[]{},Ui.shape(Ui.CHIP,0));b.setBackground(states);
                b.setSelected(i==choice[group]);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,d(46),1);
                if(i%columns!=0)lp.leftMargin=d(6);row.addView(b,lp);
            }
            if(group==0)content.addView(Ui.gap(this,16));
        }
        ScrollView scroller=new ScrollView(this);scroller.addView(content);
        UiDialog.form(this,"外观",scroller,"取消","应用",()->{
            JSONObject prefs=store.object("preferences");
            try{prefs.put("theme",choice[0]).put("accent",choice[1]);store.putObject("preferences",prefs);}
            catch(Exception e){Ui.toast(this,"设置保存失败");return false;}
            recreate();return true;
        });
    }
    private void options(LinearLayout body){
        JSONObject p=store.object("preferences");
        int mode=Math.max(0,Math.min(2,p.optInt("theme")));
        int tone=Ui.tone(p.optInt("accent",Ui.STAR));
        menu(body,"外观",THEMES[mode]+"  ·  "+Ui.TONES[tone],()->appearance(mode,tone));
        boolean incognito=p.optBoolean("incognito");
        menu(body,"无痕模式",(incognito?"已开":"已关")+" · 不保存新的搜索记录和观看进度",()->{setPref("incognito",!incognito);ShelfJob.configure(this,store);sessionTitles.clear();settings();});
        boolean autoShelf=p.optBoolean("shelfAuto",true);
        menu(body,"片库自动更新",!autoShelf?"已关 · 仍可手动检查":incognito?"无痕模式下暂停":"已开 · 后台约每 4 小时，限非计费网络",()->{
            setPref("shelfAuto",!autoShelf);
            if(!ShelfJob.configure(this,store))Ui.toast(this,"系统未允许后台任务，可在片库手动检查");
            settings();
        });
        boolean autoCheck=p.optBoolean("autoCheckSources",true);
        menu(body,"搜索自动测源",(autoCheck?"已开":"已关")+" · 仅非计费 Wi-Fi，抽检前三部首集",()->{
            setPref("autoCheckSources",!autoCheck);settings();
        });
        boolean ad=p.optBoolean("filter"),swap=p.optBoolean("switch",true);
        boolean warm=p.optBoolean("warmNext",true);
        menu(body,"下一集预加载",(warm?"已开":"已关")+" · 仅 Wi-Fi 下临近片尾时预缓冲",()->{setPref("warmNext",!warm);settings();});
        boolean smart=p.optBoolean("smartRoute",true),auto=p.optBoolean("autoStall",false);
        menu(body,"智能优选线路",(smart?"已开":"已关")+" · 参考历史首帧、速度、成功率及卡顿",()->{setPref("smartRoute",!smart);settings();});
        menu(body,"持续卡顿时换源",auto?"等待 10 秒后自动换线":"等待 5 秒后询问",()->{setPref("autoStall",!auto);settings();});
        menu(body,"失败自动换源",(swap?"已开":"已关")+" · 仅切换同一集的线路",()->{setPref("switch",!swap);settings();});
        menu(body,"HLS 广告过滤",(ad?"已开":"已关")+" · 仅过滤明确标记的点播广告",()->{setPref("filter",!ad);settings();});
    }
    private boolean wide(){
        android.content.res.Configuration c=getResources().getConfiguration();
        return !Ui.tv(this)&&c.smallestScreenWidthDp>=600&&c.screenWidthDp>c.screenHeightDp;
    }
    private void quickLinks(LinearLayout body){
        HorizontalScrollView rail=new HorizontalScrollView(this);
        LinearLayout links=Ui.row(this);
        String[] labels={"电影热榜","剧集热榜","高分","最新电影","动画","纪录片"};
        String[] tags={"热门","热门","高分","最新","动画","纪录片"};
        for(int i=0;i<labels.length;i++){
            final int at=i;
            View chip=Ui.soft(this,labels[i],()->browse(at==1||at==5?"tv":"movie",tags[at]));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.rightMargin=Ui.dp(this,7);links.addView(chip,lp);
        }
        rail.setHorizontalScrollBarEnabled(false);rail.addView(links);body.addView(rail);body.addView(Ui.gap(this,8));
    }
    private OrbitArt cosmos;
    private void mine(){
        reset("my");
        LinearLayout body=Ui.column(this);mainScroll=Ui.scroll(this,body);
        if(wide()){int side=d(Math.max(0,(getResources().getConfiguration().screenWidthDp-770)/2));body.setPadding(side,0,side,0);}
        content.addView(mainScroll,new LinearLayout.LayoutParams(-1,0,1));
        boolean compact=getResources().getConfiguration().screenHeightDp<700;
        body.addView(Ui.gap(this,compact?8:32));
        ImageView mascot=new ImageView(this);
        mascot.setImageDrawable(new OrbitArt.Badge(getDrawable(R.drawable.xiaoxing)));
        mascot.setScaleType(ImageView.ScaleType.FIT_XY);
        body.addView(mascot,new LinearLayout.LayoutParams(-1,d(compact?87:112)));
        TextView title=Ui.heading(this,"影小星");title.setTextSize(compact?20:23);
        title.setLetterSpacing(.12f);title.setGravity(Gravity.CENTER);
        title.setShadowLayer(d(5),0,0,Ui.night?0xff030a28:0x99ffffff);
        body.addView(title,new LinearLayout.LayoutParams(-1,-2));
        body.addView(Ui.gap(this,compact?18:30));
        LinearLayout panel=Ui.column(this);
        panel.setBackground(Ui.glassPanel(this));panel.setPadding(d(6),d(6),d(6),d(6));
        body.addView(panel,new LinearLayout.LayoutParams(-1,-2));
        String[] titles={"离线缓存","我的片库","观看记录","设置"};
        String[] icons={"download","star","history","sliders"};
        String[] notes={"下载与播放",store.array("favorites").length()+" 部",store.array("history").length()+" 条","外观、播放与片源"};
        Runnable[] actions={()->startActivity(new Intent(this,OfflineActivity.class)),()->saved("favorites"),()->saved("history"),this::settings};
        for(int k=0;k<titles.length;k++){
            final int at=k;
            if(k>0){
                View line=new View(this);line.setBackgroundColor(Ui.night?0x295da7ec:0x23406cc9);
                LinearLayout.LayoutParams divider=new LinearLayout.LayoutParams(-1,Math.max(1,d(1)));
                divider.setMargins(d(68),0,d(16),0);panel.addView(line,divider);
            }
            LinearLayout row=Ui.row(this);int pad=d(compact?11:18);row.setPadding(d(12),pad,d(10),pad);
            row.setBackground(Ui.control(0,Ui.ACCENT_SOFT,18));Ui.focusable(row,this);row.setOnClickListener(v->actions[at].run());
            ImageView icon=new ImageView(this);
            int hue=Ui.space?(Ui.night?new int[]{0xff52efff,0xffae98ff,0xff73b6ff,0xff86e6de}:new int[]{0xff007bad,0xff6241cf,0xff265fe3,0xff007f80})[k]:Ui.ACCENT_DEEP;
            icon.setBackground(Ui.instrument(this,hue));
            icon.setImageDrawable(new NavIcon(icons[k],d(22),hue));icon.setScaleType(ImageView.ScaleType.CENTER);
            row.addView(icon,new LinearLayout.LayoutParams(d(42),d(42)));
            TextView name=Ui.label(this,titles[k],16,Ui.TEXT);name.setTypeface(null,android.graphics.Typeface.BOLD);name.setPadding(d(12),0,d(6),0);
            row.addView(name);
            TextView hint=Ui.label(this,notes[k],13,Ui.MUTED);hint.setGravity(Gravity.END);hint.setPadding(0,0,d(6),0);
            row.addView(hint,new LinearLayout.LayoutParams(0,-2,1));
            ImageView more=new ImageView(this);more.setImageDrawable(new NavIcon("chevron",d(18),Ui.FAINT));row.addView(more);
            panel.addView(row);
        }
    }
    private void clearAppCache(){startActivity(new Intent(this,CacheActivity.class));}
    private void settings(){
        if(!page.equals("settings"))pushBack();
        reset("settings");LinearLayout body=Ui.column(this);
        mainScroll=Ui.scroll(this,body);content.addView(mainScroll,new LinearLayout.LayoutParams(-1,0,1));
        if(wide()){int side=d(Math.max(0,(getResources().getConfiguration().screenWidthDp-770)/2));body.setPadding(side,0,side,0);}
        groupLabel(body,"外观与播放");options(body);
        groupLabel(body,"片源与数据");
        boolean wifiOnly=store.object("preferences").optBoolean("wifiOnly");
        menu(body,"仅用 Wi-Fi 下载",(wifiOnly?"已开":"已关")+" · 离开 Wi-Fi 暂停，重新连接后继续",()->{
            setPref("wifiOnly",!wifiOnly);DownloadTraffic.monitor(this,!wifiOnly);settings();
        });
        menu(body,"清理应用缓存","海报和片单，不含离线视频",this::clearAppCache);
        menu(body,"源管理","添加、启停与检查地址",this::sources);
        menu(body,"批量测活","检查全部源或所有直播频道",()->UiDialog.list(this,"批量测活",new String[]{"所有源地址","所有直播频道"},-1,n->ProbeActivity.launch(this,n==0?"sources":"allChannels")));menu(body,"局域网同步","扫码传送收藏、进度、偏好和自选片源",()->startActivityForResult(new Intent(this,SyncActivity.class),1500));menu(body,"配置导入 / 导出","备份源、收藏与观看记录",this::transfer);groupLabel(body,"关于");menu(body,"隐私与许可","本地数据与开源信息",this::privacy);menu(body,"关于影小星",getString(R.string.app_name)+" "+BuildConfig.VERSION_NAME,this::about);status.setText("设置自动保存在本机");}
    private void groupLabel(LinearLayout parent,String title){
        TextView name=Ui.label(this,title,14,Ui.MUTED);
        name.setTextColor(Ui.ACCENT_DEEP);name.setTypeface(null,android.graphics.Typeface.BOLD);name.setPadding(d(4),d(18),0,d(10));parent.addView(name);
    }
    private void menu(LinearLayout parent,String title,String subtitle,Runnable action){
        LinearLayout card=Ui.row(this);card.setBackground(Ui.focus());
        card.setPadding(d(15),d(12),d(14),d(12));Ui.focusable(card,this);
        card.setOnClickListener(v->action.run());
        LinearLayout copy=Ui.column(this);copy.addView(Ui.label(this,title,16,Ui.TEXT));
        TextView sub=Ui.label(this,subtitle,13,Ui.MUTED);
        if(title.equals("外观")){
            android.graphics.drawable.GradientDrawable swatch=Ui.circle(Ui.ACCENT);
            swatch.setBounds(0,0,d(11),d(11));sub.setCompoundDrawables(swatch,null,null,null);sub.setCompoundDrawablePadding(d(6));
        }
        copy.addView(Ui.gap(this,4));copy.addView(sub);
        card.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
        if(subtitle.startsWith("已开")||subtitle.startsWith("已关")){
            boolean on=subtitle.startsWith("已开");
            sub.setText(subtitle.substring(5).trim());
            FrameLayout track=new FrameLayout(this);track.setBackground(Ui.pill(this,on?Ui.ACCENT:Ui.FAINT));
            View thumb=new View(this);thumb.setBackground(Ui.circle(0xffffffff));
            FrameLayout.LayoutParams pin=new FrameLayout.LayoutParams(d(19),d(19),Gravity.CENTER_VERTICAL|(on?Gravity.END:Gravity.START));
            pin.setMargins(d(3),0,d(3),0);track.addView(thumb,pin);
            LinearLayout.LayoutParams slot=new LinearLayout.LayoutParams(d(44),d(25));slot.leftMargin=d(12);card.addView(track,slot);
            card.setContentDescription(title+"，"+(on?"已开启":"已关闭"));
        }else{
            ImageView arrow=new ImageView(this);arrow.setImageDrawable(new NavIcon("chevron",d(18),Ui.FAINT));
            card.addView(arrow,new LinearLayout.LayoutParams(d(18),d(18)));
        }
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=d(8);parent.addView(card,lp);
        card.setOnFocusChangeListener((v,focused)->sub.setTextColor(focused?Ui.TEXT:Ui.MUTED));
    }
    private void privacy(){LinearLayout body=Ui.column(this);Ui.padding(body,4);body.addView(Ui.label(this,"源配置、收藏、观看记录和搜索历史保存在设备本地。智能选源在本机记录近期线路表现与剧集偏好，清理应用缓存可移除。投屏仅在主动使用时搜索局域网电视，确认后将完整媒体地址发给所选电视，不转发播放请求头。局域网同步仅在主动配对并核对后传输，二维码识别由 ZXing 在本机完成。调试用的异常记录只在本机短暂保存异常类型和栈位置。部分直播和自定义地址可能使用明文 HTTP。导出的备份可能含私有地址，请勿公开分享。应用不设置账号，不收集遥测，也没有内置广告。搜索、推荐、封面和播放请求会直接发送到你配置的源。\n\n首页只使用已启用的片源；图片会缓存到应用私有目录。离线视频、下载地址和任务信息存放在应用私有空间，不进入配置备份。配置导出由你选择文件位置，卸载应用会删除本地数据。\n\n片库自动更新会向已启用片源查询收藏的影片 ID。后台限非计费网络，可在设置中关闭。搜索自动测源仅在非计费 Wi-Fi 下抽检首集，会向相应片源和媒体服务发送请求，可在设置中关闭。拼音候选在本机匹配，字音数据来自 Unicode Unihan（Unicode License V3）。\n\n本项目基于 LibreSpark/LibreTV，按 AGPL-3.0-or-later 提供源码。Media3 和 ZXing 使用 Apache-2.0；兼容版 CA 数据使用 MPL-2.0。",14,Ui.MUTED));UiDialog.custom(this,"隐私与开源",body,"完整许可",()->{try(InputStream in=getAssets().open("LICENSE.txt");ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[4096];int read;while((read=in.read(b))!=-1)out.write(b,0,read);LinearLayout text=Ui.column(this);text.addView(Ui.label(this,out.toString("UTF-8"),12,Ui.MUTED));UiDialog.custom(this,"开源许可",text,null,null);}catch(Exception e){Ui.message(this,"许可见源码仓库");}});}
    private void reset(String next){
        if(cosmos!=null)cosmos.profile("my".equals(next));
        cancelGuide();
        cancelShelf();cancelHints();hintRail=null;cancelSamples();picked.clear();shelfManaging=false;if(!next.equals("favorites"))shelfTab=0;
        // 先把当前页的视觉状态存下来 —— 无论这次是切换页面还是原地重建
        saveSnapshot();
        generation++;for(Future<?> task:tasks)task.cancel(true);tasks.clear();page=next;recentSearch=null;ranking=null;sectionTitles.clear();status.setVisibility(!Ui.tv(this)&&(next.equals("home")||next.equals("my"))?View.GONE:View.VISIBLE);content.removeAllViews();items.clear();shown.clear();grouped.clear();list=null;query=null;emptyTitle=null;emptyHint=null;group="全部分组";mainScroll=null;status.setText("");
        String selected=next.equals("live")?"live":next.equals("vod")?"home":next.equals("home")||next.startsWith("catalog")?"home":"my";for(Map.Entry<String,Button> nav:navigation.entrySet())Ui.selectNav(nav.getValue(),nav.getKey().equals(selected));
        // 只有二级页面才显示顶栏：一级页面（首页 / 点播 / 直播 / 我的）是主导航，
        // 顶栏留着只会占掉一整行高度，把内容挤到首屏之外。
        // 源管理的入口在「我的」里，顶栏不再重复放一个。
        boolean primary=next.equals("home")||next.equals("live")||next.equals("my");
        if(headerView!=null)headerView.setVisibility(primary?View.GONE:View.VISIBLE);
        if(pageTitle!=null)pageTitle.setText(primary?"":titleFor(next));
        if(backButton!=null)backButton.setVisibility(primary?View.GONE:View.VISIBLE);
        // 页面搭好后把滚动位置、搜索词、焦点位置还原回去
        content.post(this::restoreSnapshot);
    }
    /** 二级页面的顶栏标题：一级页面没有顶栏，这里只管二级 */
    private String titleFor(String key){
        if(key.startsWith("catalog:"))return key.startsWith("catalog:tv")?"发现剧集":"发现电影";
        if(key.equals("favorites"))return "我的片库";
        if(key.equals("history"))return "观看记录";
        if(key.equals("settings"))return "设置";if(key.equals("vod"))return "搜索结果";if(key.equals("sources"))return "源管理";
        return "影小星";
    }
    private void searchBox(String hint,Runnable action){
        query=Ui.input(this,hint);query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);content.addView(Ui.searchField(this,hint,query,action));
        // 搜索框和下面的内容之间留一段空白：贴着排会显得挤成一团
        content.addView(Ui.gap(this,16));
    }
    private void createList(){
        ListView rows=new ListView(this);rows.setDivider(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));rows.setDividerHeight(Ui.dp(this,7));rows.setChoiceMode(ListView.CHOICE_MODE_SINGLE);rows.setFocusable(true);list=rows;
        list.setAdapter(new ChannelAdapter(this,store,shown,channelHealth,guide));
        list.setOnItemClickListener((parent,v,p,id)->open(shown.get(p)));
        list.setOnItemLongClickListener((parent,v,p,id)->{itemMenu(shown.get(p));return true;});
        content.addView(list,new LinearLayout.LayoutParams(-1,0,1));
    }
    /**
     * 刷新列表，并保住滚动位置。
     *
     * 搜索时每个源到达都会触发一次刷新，而原生 ListView/GridView 在
     * notifyDataSetChanged 之后会把列表弹回顶部——用户刚看到第 5 条结果，
     * 下一个源一回来就被甩回第一屏。记录首行位置再还原即可避免。
     * （原生 Adapter 没有 notifyItemRangeInserted 这类局部刷新 API，
     *   那是 RecyclerView 才有的；这里靠增量聚合 + 视图复用把整表刷新的代价压下来。）
     */
    private void refresh(){
        if(list==null)return;
        int position=list.getFirstVisiblePosition(),offset=list.getTop();
        BaseAdapter adapter=(BaseAdapter)list.getAdapter();
        if(adapter instanceof ChannelAdapter)((ChannelAdapter)adapter).update(channelHealth,guide);
        else adapter.notifyDataSetChanged();
        if(position>0)list.post(()->list.setSelectionFromTop(position,offset));
    }
    private void createGrid(){PosterGrid grid=new PosterGrid(this);int width=(int)(getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density)-(Ui.tv(this)?210:32);int columns=Math.max(3,width/(Ui.tv(this)?150:wide()?148:112));grid.setNumColumns(columns);grid.setSelector(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));grid.setHorizontalSpacing(Ui.dp(this,8));grid.setVerticalSpacing(Ui.dp(this,12));grid.setClipToPadding(false);grid.setPadding(0,Ui.dp(this,8),0,Ui.dp(this,12));int cardWidth=Math.max(88,(width-(columns-1)*8)/columns);
        grid.setAdapter(new BaseAdapter(){public int getCount(){return shown.size();}public Object getItem(int p){return shown.get(p);}public long getItemId(int p){return p;}
            // 复用被回收的卡片：只换内容不重建视图层级，滚动时不再反复创建 View 与触发图片加载
            public View getView(int p,View old,ViewGroup parent){Catalog.Item item=shown.get(p);View card=old instanceof LinearLayout?old:Ui.poster(MainActivity.this,item,cardWidth,()->open(item));if(card==old)Ui.rebindPoster(MainActivity.this,card,item,()->open(item));if(page.equals("history")&&!Ui.tv(MainActivity.this)){
                FrameLayout art=(FrameLayout)((LinearLayout)card).getChildAt(0);
                ImageButton remove;
                if(art.getChildCount()==3){
                    remove=new ImageButton(MainActivity.this);remove.setBackground(Ui.circle(0xbe101824));
                    remove.setImageDrawable(new NavIcon("close",d(18),0xffffffff));remove.setFocusable(false);
                    FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(d(34),d(34),Gravity.END|Gravity.TOP);lp.setMargins(0,d(4),d(4),0);art.addView(remove,lp);
                }else remove=(ImageButton)art.getChildAt(3);
                remove.setContentDescription("删除观看记录："+item.title);
                remove.setVisibility(picked.isEmpty()?View.VISIBLE:View.GONE);
                remove.setOnClickListener(v->deleteFromGroup(item));
            }
            if(page.equals("history")||page.equals("favorites"))bindSaved((LinearLayout)card,item);
            card.setOnClickListener(null);card.setClickable(false);card.setFocusable(false);card.setTag(Integer.valueOf(p));card.setSelected(p==grid.getSelectedItemPosition());return card;}});
        // 滚到底就自动续下一批：手机是滚到底触发，电视是选中项走到末尾触发（同步在 syncSelection 里）。
        grid.setOnScrollListener(new android.widget.AbsListView.OnScrollListener(){
            @Override public void onScroll(AbsListView view,int first,int visible,int total){if(visible>0&&first+visible>=total-3)maybeLoadMore(total-1);}
            @Override public void onScrollStateChanged(AbsListView view,int state){}});
        // GridView owns selection and activation: child click listeners bypass remote item clicks.
        grid.setOnItemClickListener((parent,v,p,id)->{
            if(p<0||p>=shown.size())return;
            Catalog.Item it=shown.get(p);
            if(page.equals("history")){
                if(!picked.isEmpty())togglePicked(it);else open(it);
            }else if(page.equals("favorites")&&shelfManaging)toggleShelf(it);else open(it);
        });
        grid.setOnItemLongClickListener((parent,v,p,id)->{if(p>=0&&p<shown.size())itemMenu(shown.get(p));return true;});
        grid.setOnKeyListener((v,key,event)->{int p=grid.getSelectedItemPosition();if(p<0||p>=shown.size())return false;if(key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_NUMPAD_ENTER){int action=event.getAction();
            // 点击放在按键「抬起」时做，不能放在按下时。
            //
            // 按下时就打开详情页的话，同一个按键的抬起事件会被漏给新打开的页面 ——
            // 新页面里当前带焦点的控件会因此被"顺手"点一下（以前落在返回箭头上，
            // 表现为详情页一开就自己关掉；落在播放键上就变成一开就自动播放）。
            // 抬起事件被本页吃掉，漏给新页面的就只剩一次干净的按下。
            if(action==KeyEvent.ACTION_DOWN){gridPressed=false;return true;}
            if(action==KeyEvent.ACTION_UP&&!event.isCanceled()&&!gridPressed){gridPressed=true;grid.performItemClick(grid.getSelectedView(),p,grid.getAdapter().getItemId(p));}
            return true;}if(key==KeyEvent.KEYCODE_MENU){if(event.getAction()==KeyEvent.ACTION_UP)itemMenu(shown.get(p));return true;}return false;});        list=grid;content.addView(grid,new LinearLayout.LayoutParams(-1,0,1));LinearLayout empty=Ui.column(this);empty.setGravity(Gravity.CENTER);Ui.padding(empty,24);
        ImageView emblem=new ImageView(this);emblem.setImageDrawable(new NavIcon(page.equals("favorites")?"star":page.equals("history")?"history":"search",d(30),Ui.ACCENT_DEEP));
        emblem.setScaleType(ImageView.ScaleType.CENTER);emblem.setBackground(Ui.circle(Ui.ACCENT_SOFT));
        empty.addView(emblem,new LinearLayout.LayoutParams(d(66),d(66)));empty.addView(Ui.gap(this,16));
        emptyTitle=Ui.heading(this,page.equals("vod")?"想看什么，搜一下":page.equals("favorites")?"还没有收藏":page.equals("history")?"最近观看会显示在这里":"正在准备片单");emptyTitle.setGravity(Gravity.CENTER);empty.addView(emptyTitle);empty.addView(Ui.gap(this,12));emptyHint=Ui.label(this,page.equals("vod")?"输入片名，查找所有已启用的片源":"发现喜欢的故事，随时回来继续看",14,Ui.MUTED);emptyHint.setGravity(Gravity.CENTER);empty.addView(emptyHint);empty.addView(Ui.gap(this,18));if(page.startsWith("catalog"))empty.addView(Ui.soft(this,"重新加载",()->loadCatalog(false)));else if(!page.equals("vod"))empty.addView(Ui.soft(this,"去发现",this::home));content.addView(empty,new LinearLayout.LayoutParams(-1,0,1));grid.setEmptyView(empty);}
    /**
     * 影片网格。
     *
     * 遥控器在网格里移动时，动的是 GridView 自己的「选中项」，
     * 子视图既拿不到焦点、也不一定拿到选中态 —— 卡片因此没有淡青底，
     * 副标题的灰字就一直灰着，看不清自己停在哪一张。
     *
     * 所以这里在每帧排版之后，把选中位置显式写到可见卡片上（state_selected）：
     * 卡片的底色与文字色都跟着这个状态走（见 Ui.cardText）。
     */
    private final class PosterGrid extends GridView {
        PosterGrid(android.content.Context c){super(c);}
        @Override protected void dispatchDraw(android.graphics.Canvas canvas){
            super.dispatchDraw(canvas);
            syncSelection();
        }
    }
    /** 把网格的选中位置同步到可见卡片：选中卡片换淡青底，灰字换成深色字。 */
    private void syncSelection(){
        if(!(list instanceof PosterGrid))return;
        PosterGrid grid=(PosterGrid)list;
        int selected=grid.getSelectedItemPosition();
        for(int n=0;n<grid.getChildCount();n++){
            View child=grid.getChildAt(n);
            if(child==null)continue;
            // 卡片在网格里的位置：绑定时记在 tag 上
            // （getPosition 是 AdapterView 的方法，GridView 直接继承 AbsListView，没有）
            Object tag=child.getTag();
            int position=tag instanceof Integer?((Integer)tag).intValue():-1;
            boolean on=cardSelected(position,selected);
            if(child.isSelected()!=on)child.setSelected(on);
        }
        maybeLoadMore(selected);
    }
    /**
     * 卡片是不是当前选中项。
     *
     * 选中态是遥控器唯一的落点提示：卡片换上淡青底，灰字换成深色字（见 Ui.cardText）。
     * 位置对不上就一律按「没选中」处理 —— 宁可不高亮，也不能高亮错的那一张。
     */
    static boolean cardSelected(int position,int selected){return selected>=0&&position==selected;}
    /**
     * 要不要自动续下一批片单。
     *
     * 电视端：选中项走到末尾三张以内就该续（遥控器一路往下走到底即可）。
     * 手机端：滚动到底同样传末尾位置进来。
     * 非片单页（搜索结果、收藏、记录）没有分页，不参与。
     */
    static boolean shouldLoadMore(boolean catalogPage,int selected,int total){return catalogPage&&selected>=0&&total>0&&selected>=total-3;}
    /**
     * 选中项走到末尾就自动续下一批，不再让用户去点「加载更多」。
     *
     * 电视端靠选中位置触发（遥控器一路往下走到底即可），
     * 手机端靠滚动到底触发（onScroll 里调到这里）。
     */
    private void maybeLoadMore(int selected){
        if(!shouldLoadMore(page.startsWith("catalog"),selected,shown.size()))return;
        loadCatalog(true);
    }
    /**
     * 焦点要不要交给结果网格。
     *
     * 只在电视端做 —— 手机是手指点哪儿就是哪儿，焦点落在哪不影响操作。
     * 网格已经有内容、而且焦点还没落在网格里时才交：焦点已经在网格里就别抢，
     * 否则用户翻到第几张就被拽回第一张。
     */
    static boolean shouldFocusGrid(boolean tv,boolean hasItems,boolean gridHasFocus){
        return tv&&hasItems&&!gridHasFocus;
    }
    /**
     * 把焦点交给结果网格的第一张卡片。
     *
     * 遥控器场景下焦点默认留在左侧导航栏：进到搜索页后焦点还挂在导航的「首页」按钮上，
     * 用户顺手按一次 OK 就被带回首页 —— 表现就是「点了剧集却返回了，并没有去到详情页」。
     *
     * 所以内容一就位就把焦点放到第一张卡片上，同时点亮它的选中态，
     * 用户按 OK 直接进详情页。
     */
    private void focusGrid(){
        if(!Ui.tv(this)||!(list instanceof PosterGrid))return;
        PosterGrid grid=(PosterGrid)list;
        if(shown.isEmpty())return;
        // 延后一拍再交：要等 restoreSnapshot 把页面自己的快照处理完，
        // 否则两个焦点请求会打架，最后谁生效说不准。
        grid.post(()->{
            if(isFinishing()||isDestroyed())return;
            View current=getWindow().getDecorView().findFocus();
            boolean gridHasFocus=current==grid;
            // 还没有选中项就补一个：焦点先到了、结果后到的情况，
            // 网格有焦点但没有选中项时，按 OK 什么都不会发生。
            if(grid.getSelectedItemPosition()<0)grid.setSelection(0);
            if(!shouldFocusGrid(Ui.tv(this),!shown.isEmpty(),gridHasFocus))return;
            grid.requestFocus();
        });
    }
    private TvGuide guide;
    private Probe.Session guideLoader;
    private long guideLoadedAt;
    private void cancelGuide(){
        if(guideLoader!=null){guideLoader.cancel();guideLoader=null;}
        guideVersion++;guideHandler.removeCallbacks(guideTick);
    }
    private int guideVersion;
    private final android.os.Handler guideHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable guideTick=new Runnable(){
        public void run(){
            if(!page.equals("live")||guide==null)return;
            refresh();guideHandler.postDelayed(this,30000);
        }
    };
    private void guideDialog(){
        GuideDialog.show(this,store,()->{guide=null;refresh();loadGuide(true);});
    }
    private void loadGuide(boolean manual){
        cancelGuide();
        int request=guideVersion;
        String url=store.object("tvGuide").optString("address");
        if(url.isEmpty())return;
        if(guide!=null){
            guideHandler.postDelayed(guideTick,30000);
            if(!manual&&android.os.SystemClock.elapsedRealtime()-guideLoadedAt<3600000L)return;
        }
        Probe.Session session=new Probe.Session();guideLoader=session;
        if(manual)Ui.toast(this,"正在更新节目单…");
        tasks.add(workers.submit(()->{
            try{
                TvGuide parsed=session.guide(url);
                runOnUiThread(()->{
                    if(request!=guideVersion||!page.equals("live")||isDestroyed())return;
                    guide=parsed;guideLoadedAt=android.os.SystemClock.elapsedRealtime();guideHandler.removeCallbacks(guideTick);guideTick.run();
                    if(manual){
                        int matched=0;
                        for(Catalog.Item it:items)if(!parsed.info(it,System.currentTimeMillis()).isEmpty())matched++;
                        Ui.toast(this,"已匹配 "+matched+" 个频道的节目");
                    }
                });
            }catch(Exception error){
                runOnUiThread(()->{if(request==guideVersion&&page.equals("live")&&!isDestroyed())Ui.toast(this,"节目单不可用，请检查地址和 XMLTV 格式");});
            }finally{session.cancel();}
        }));
    }
    private void filter(){
        shown.clear();String q=query==null?"":query.getText().toString().trim().toLowerCase(Locale.ROOT).replace("-","").replace("央视","cctv").replace("中央","cctv");
        boolean recent=page.equals("live")&&group.equals("最近观看");
        List<Catalog.Item> candidates=recent?Television.recent(items,store.items("history")):items;
        for(Catalog.Item item:candidates)if((q.isEmpty()||item.title.toLowerCase(Locale.ROOT).replace("-","").contains(q))&&(recent||group.equals("全部分组")||group.equals(item.group))&&(!onlyAvailable||channelHealth.optJSONObject(item.url)!=null&&channelHealth.optJSONObject(item.url).optBoolean("ok")))shown.add(item);
        refresh();status.setText(recent&&shown.isEmpty()?"暂无匹配的最近频道":onlyAvailable&&shown.isEmpty()?"暂无可连接结果，请先测活或切换订阅":"共 "+shown.size()+" 项 · 长按或按菜单键收藏");
    }
    private List<JSONObject> sourcesOf(String type){List<JSONObject> out=new ArrayList<>();JSONArray array=store.array("sources");for(int n=0;n<array.length();n++){JSONObject s=array.optJSONObject(n);if(s!=null&&type.equals(s.optString("type"))&&s.optBoolean("enabled",true))out.add(s);}return out;}
    private void probeLiveRoutes(){
        List<Catalog.Item> all=new ArrayList<>();
        for(Catalog.Item it:shown){all.add(it);all.addAll(it.tvRoutes);}
        ProbeActivity.channels(this,all);
    }
    private void live(){
        reset("live");onlyAvailable=false;liveSources=sourcesOf("live");content.addView(Ui.gap(this,12));LinearLayout tvTitle=Ui.row(this);
        tvTitle.addView(Ui.heading(this,"电视直播"),new LinearLayout.LayoutParams(0,-2,1));
        tvTitle.addView(Ui.link(this,"湖北卫视 · 官网 ↗",()->{
            try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.hbtv.com.cn/app/tv/431")));}
            catch(ActivityNotFoundException e){Ui.toast(this,"没有可用的浏览器");}
        }));content.addView(tvTitle);content.addView(Ui.gap(this,12));searchBox("搜索央视、卫视或地方台",this::filter);
        // 源与分组都用胶囊行，不用系统 Spinner：系统下拉是默认蓝白样式，与品牌脱节，遥控器操作也不顺手
        sourceRow=Ui.row(this);
        sourceRow.addView(Ui.chipOutline(this,"全部频道",false,()->loadLive(0)));
        for(int n=0;n<liveSources.size();n++){
            final int index=n+1;
            sourceRow.addView(Ui.chipOutline(this,liveSources.get(n).optString("name"),false,()->loadLive(index)));
        }
        if(liveSources.isEmpty())sourceRow.setVisibility(View.GONE);
        HorizontalScrollView sourceScroll=new HorizontalScrollView(this);sourceScroll.setHorizontalScrollBarEnabled(false);sourceScroll.setTag("h:liveSource");sourceScroll.addView(sourceRow);
        groupRow=Ui.row(this);HorizontalScrollView groupScroll=new HorizontalScrollView(this);groupScroll.setHorizontalScrollBarEnabled(false);groupScroll.setTag("h:liveGroup");groupScroll.addView(groupRow);
        LinearLayout pickers=Ui.column(this);pickers.addView(sourceScroll);pickers.addView(Ui.gap(this,8));pickers.addView(groupScroll);content.addView(pickers);
        LinearLayout actions=Ui.row(this);actions.setPadding(0,d(8),0,d(12));actions.addView(Ui.link(this,"当前列表测活",()->{if(!shown.isEmpty())probeLiveRoutes();else Ui.toast(this,"请先载入频道");}));actions.addView(Ui.link(this,"全部测活",()->ProbeActivity.launch(this,"allChannels")));Button healthy=Ui.soft(this,"仅可连接",()->{});healthy.setOnClickListener(v->{onlyAvailable=!onlyAvailable;healthy.setSelected(onlyAvailable);filter();});healthy.setOnClickListener(v->{onlyAvailable=!onlyAvailable;healthy.setSelected(onlyAvailable);healthy.setText(onlyAvailable?"✓ 仅可连接":"仅可连接");filter();});
        actions.addView(Ui.link(this,"节目单",this::guideDialog),0);actions.addView(healthy);HorizontalScrollView tools=new HorizontalScrollView(this);tools.setHorizontalScrollBarEnabled(false);tools.addView(actions);content.addView(tools);createList();
        if(restoreLiveIndex>=0){liveSourceIndex=restoreLiveIndex;restoreLiveIndex=-1;}
        if(liveSourceIndex>liveSources.size())liveSourceIndex=0;
        if(!liveSources.isEmpty()){loadLive(liveSourceIndex);loadGuide(false);}
        else status.setText("请到「我的 → 设置 → 源管理」添加有权使用的电视 M3U 订阅");
    }
    private void markChip(LinearLayout row,int index){
        for(int n=0;n<row.getChildCount();n++)row.getChildAt(n).setSelected(n==index);
    }
    private void liveResults(Map<Integer,List<Catalog.Item>> lists){
        items.clear();items.addAll(Television.merge(lists.values(),channelHealth));
        if(!items.isEmpty())sourceRow.setVisibility(View.VISIBLE);
        List<String> groups=new ArrayList<>();groups.add("全部分组");groups.add("最近观看");
        for(Catalog.Item channel:items)if(!groups.contains(channel.group))groups.add(channel.group);
        if(!groups.contains(group))group="全部分组";
        groupRow.removeAllViews();
        for(String value:groups){
            Button chip=Ui.chipOutline(this,value,group.equals(value),()->{
                group=value;markChip(groupRow,groups.indexOf(value));filter();
            });
            chip.setPadding(d(10),0,d(10),0);groupRow.addView(chip);
        }
        filter();
    }
    private void loadLive(int selected){
        liveSourceIndex=selected;markChip(sourceRow,selected);
        final int token=++generation;group=restoreGroup.isEmpty()?"全部分组":restoreGroup;restoreGroup="";
        Map<Integer,List<Catalog.Item>> lists=new TreeMap<>();
        int expected=selected==0?liveSources.size():1;
        AtomicInteger remaining=new AtomicInteger(expected);
        for(int n=0;n<liveSources.size();n++){
            if(selected>0&&selected!=n+1)continue;
            final int slot=n;JSONObject s=liveSources.get(n);
            String address=s.optString("url");
            lists.put(slot,Television.channels(store.cached("playlist:"+address),address));
            tasks.add(workers.submit(()->{
                List<Catalog.Item> channels=new ArrayList<>();
                try{
                    channels.addAll(Television.parse(Net.get(address),address));
                    for(Catalog.Item it:channels){it.sourceName=s.optString("name");it.source=address;}
                    if(!channels.isEmpty())store.cache("playlist:"+address,channels);
                }catch(Exception unavailable){/* 仅回退至经过频道筛选的本机缓存 */ }
                runOnUiThread(()->{
                    if(!current(token))return;
                    if(!channels.isEmpty())lists.put(slot,channels);
                    liveResults(lists);
                    if(remaining.decrementAndGet()==0&&items.isEmpty())
                        status.setText("未获取到可用的电视频道，请检查网络或到设置管理电视源");
                });
            }));
        }
        liveResults(lists);status.setText("正在更新电视频道…");
    }
    // 只保留首页搜索结果，不再有独立找片栏目。
    private int sortMode;
    private String searchTerm="";
    private Probe.Session sampling;
    private boolean inFront;
    private final LinkedHashSet<String> sessionTitles=new LinkedHashSet<>();
    private void cancelSamples(){
        if(sampling!=null)sampling.cancel();
        sampling=null;
    }
    private void sampleSources(Catalog.Item item){
        checkResults(Collections.singletonList(item),false);
    }
    private void searchComplete(){
        if(!store.object("preferences").optBoolean("incognito")){
            for(Catalog.Item result:shown){
                if(result.title.length()<=160)sessionTitles.add(result.title);
                if(sessionTitles.size()>240)sessionTitles.remove(sessionTitles.iterator().next());
            }
            if(inFront&&sampling==null&&store.object("preferences").optBoolean("autoCheckSources",true)&&SearchChecks.allowed(this)&&!shown.isEmpty())
                checkResults(shown.subList(0,Math.min(3,shown.size())),true);
        }
        if(query!=null&&query.getText().toString().trim().matches("(?i)[a-z0-9 ]+"))vodHints();
    }
    private void checkResults(List<Catalog.Item> cards,boolean automatic){
        List<SearchChecks.Job> jobs=new ArrayList<>();
        for(Catalog.Item card:cards){
            List<Catalog.Item> choices=grouped.get(SearchTools.key(card));
            if(choices!=null&&!choices.isEmpty())jobs.add(new SearchChecks.Job(card,choices));
        }
        if(jobs.isEmpty())return;
        cancelSamples();
        Context app=getApplicationContext();
        Probe.Session session=automatic?new Probe.Session(()->SearchChecks.allowed(app)):new Probe.Session();
        sampling=session;int ticket=generation;
        status.setText(automatic?"Wi-Fi · 正在抽检首集媒体…":"正在抽检「"+cards.get(0).title+"」首集媒体…");
        tasks.add(workers.submit(()->{
            long start=System.nanoTime();
            for(SearchChecks.Job job:jobs){
                if(session.cancelled()||Thread.currentThread().isInterrupted())break;
                if(automatic&&System.nanoTime()-start>TimeUnit.SECONDS.toNanos(15))break;
                String label=job.run(session,automatic);
                if(label==null)break;
                runOnUiThread(()->{
                    if(!current(ticket)||sampling!=session||session.cancelled())return;
                    for(Catalog.Item card:shown)if(SearchTools.key(card).equals(job.key)){
                        int currentCount=SearchChecks.distinct(grouped.get(job.key)).size();
                        if(currentCount==job.total)card.remarks=label;
                        break;
                    }
                    refresh();
                });
            }
            runOnUiThread(()->{
                if(!current(ticket)||sampling!=session)return;
                status.setText(session.cancelled()?"抽检已停止 · 长按可手动测源":"仅抽检首集 · 长按可重测全部来源");
                cancelSamples();
            });
        }));
    }
    private void sortSearch(){SearchTools.sort(shown,sortMode,searchTerm);refresh();}
    private HorizontalScrollView hintRail;
    private void vodHints(){
        if(!page.equals("vod")||hintRail==null||query==null)return;
        cancelHints();hintRail.setVisibility(View.GONE);
        String term=query.getText().toString().trim();
        if(term.isEmpty())return;
        int token=generation;
        EditText field=query;suggestionInput=field;
        List<String> recent=new ArrayList<>(sessionTitles);
        deferred=()->suggesting=workers.submit(()->{
            List<String> names=SearchTools.suggest(store,term,recent);
            if(Thread.currentThread().isInterrupted())return;
            runOnUiThread(()->{
                if(!current(token)||field!=query||!term.equals(field.getText().toString().trim()))return;
                LinearLayout row=Ui.row(this);
                for(String name:names)if(!name.equalsIgnoreCase(term))
                    row.addView(Ui.chipOutline(this,name,false,()->namedSearch(name)));
                hintRail.removeAllViews();hintRail.addView(row);
                hintRail.setVisibility(row.getChildCount()>0?View.VISIBLE:View.GONE);
                hintRail.scrollTo(0,0);
            });
        });
        field.postDelayed(deferred,180);
    }
    private void vod(){
        if(page.equals("vod")&&list!=null)return;
        pushBack();reset("vod");searchBox("片名、拼音或首字母",this::searchVod);
        hintRail=new HorizontalScrollView(this);hintRail.setVisibility(View.GONE);
        hintRail.setHorizontalScrollBarEnabled(false);hintRail.setPadding(0,0,0,d(9));content.addView(hintRail);
        query.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(android.text.Editable text){vodHints();}
        });
        LinearLayout tabs=Ui.row(this);String[] names={"相关性","年份","更新时间"};
        for(int n=0;n<names.length;n++){
            final int mode=n;
            tabs.addView(Ui.chipOutline(this,names[n],mode==sortMode,()->{
                sortMode=mode;
                for(int i=0;i<tabs.getChildCount();i++)tabs.getChildAt(i).setSelected(i==mode);
                sortSearch();list.setSelection(0);
            }));
        }
        HorizontalScrollView rail=new HorizontalScrollView(this);rail.setHorizontalScrollBarEnabled(false);
        rail.addView(tabs);content.addView(rail);createGrid();
    }
    private void namedSearch(String name){
        if(page.startsWith("catalog:")&&!restoring)backStack.push("catalog:"+catalogType+":"+catalogTag);
        vod();query.setText(name);searchVod();
    }
    private void searchVod(){
        String term=query.getText().toString().trim();if(term.isEmpty()){Ui.toast(this,"请输入片名");return;}List<JSONObject> sources=sourcesOf("vod");if(sources.isEmpty()){Ui.message(this,"请先在「我的 → 设置 → 源管理」添加有权使用的 Apple CMS 点播源");return;}
        ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(query.getWindowToken(),0);query.clearFocus();cancelHints();hintRail.setVisibility(View.GONE);cancelSamples();searchTerm=term;for(Future<?> task:tasks)task.cancel(true);tasks.clear();store.searchHistory(term);
        
        if(emptyTitle!=null)emptyTitle.setText("正在全源搜索…");final int token=++generation;items.clear();shown.clear();grouped.clear();final Map<String,Long> latency=new HashMap<>();refresh();status.setText("正在搜索 "+sources.size()+" 个源…");AtomicInteger done=new AtomicInteger(),failed=new AtomicInteger();
        for(JSONObject source:sources)tasks.add(workers.submit(()->{long start=android.os.SystemClock.elapsedRealtime();List<Catalog.Item> found=new ArrayList<>();String failure="";try{found=Catalog.search(Net.get(cmsUrl(source.optString("url"),"videolist","wd",term)),source.optString("url"),source.optString("name"));}catch(Exception e){failed.incrementAndGet();failure=error(e);}final List<Catalog.Item> results=found;final String issue=failure;final long elapsed=android.os.SystemClock.elapsedRealtime()-start;
            // 增量聚合：每个源到达时只处理它自己的结果。
            // 旧实现每来一个源就清空并重建 grouped 与 shown 全表（结果上千时是 O(源数×总数)），
            // 9 个源就能把主线程压住，电视上表现为搜索过程中界面僵住。
            runOnUiThread(()->{if(!current(token))return;int inserted=0;for(Catalog.Item item:results){latency.put(item.source,elapsed);items.add(item);String key=SearchTools.key(item);List<Catalog.Item> choices=grouped.get(key);if(choices==null){choices=new ArrayList<>();grouped.put(key,choices);choices.add(item);Catalog.Item first=Catalog.Item.from(item.json());first.remarks=SearchChecks.label(0,0,1);shown.add(first);inserted++;}else{choices.add(item);Collections.sort(choices,(x,y)->Long.compare(latency.get(x.source),latency.get(y.source)));for(int n=0;n<shown.size();n++){Catalog.Item card=shown.get(n);if(key.equals(SearchTools.key(card))){Catalog.Item first=Catalog.Item.from(choices.get(0).json());first.remarks=SearchChecks.label(0,0,SearchChecks.distinct(choices).size());shown.set(n,first);break;}}}}sortSearch();focusGrid();int completed=done.incrementAndGet();if(completed==sources.size()&&shown.isEmpty()&&emptyTitle!=null){emptyTitle.setText("没有找到匹配的影片");emptyHint.setText("换个关键词试试，或在源管理中检查片源");}status.setText("已搜索 "+completed+"/"+sources.size()+" 个源 · "+shown.size()+" 部影片"+(failed.get()>0?" · "+failed.get()+" 个源暂不可用":"")+(items.isEmpty()&&completed==sources.size()?" · 可换个关键词或检查源":completed==sources.size()?" · 长按测源":""));if(completed==sources.size())searchComplete();});}));
    }
    static String cmsUrl(String base,String action,String key,String value){
        Uri uri=Uri.parse(base);Uri.Builder builder=uri.buildUpon().clearQuery();for(String name:uri.getQueryParameterNames())if(!Arrays.asList("ac","wd","ids","pg").contains(name))for(String v:uri.getQueryParameters(name))builder.appendQueryParameter(name,v);
        builder.appendQueryParameter("ac",action);if(key!=null)builder.appendQueryParameter(key,value);return builder.build().toString();
    }
    private Library library;
    private int shelfTab;
    private final Set<String> picked=new LinkedHashSet<>();
    private LinearLayout historyTools;
    private boolean shelfManaging;
    private LinearLayout shelfTools;
    private void toggleShelf(Catalog.Item it){
        String id=Store.itemKey(it);if(!picked.add(id))picked.remove(id);
        shelfBar();refresh();
    }
    private void shelfBar(){
        shelfTools.removeAllViews();
        if(!shelfManaging){
            shelfTools.addView(Ui.label(this,"共 "+shown.size()+" 项",14,Ui.MUTED),new LinearLayout.LayoutParams(0,-2,1));
            Button check=Ui.link(this,shelfSession==null?"立即检查":"检查中…",()->checkShelf(true));
            check.setEnabled(shelfSession==null&&!items.isEmpty());shelfTools.addView(check);
            shelfTools.addView(Ui.link(this,"批量管理",()->{shelfManaging=true;shelfBar();refresh();}));
            return;
        }
        shelfTools.addView(Ui.link(this,"取消",this::cancelPicking));
        shelfTools.addView(Ui.label(this,"已选 "+picked.size(),14,Ui.ACCENT_DEEP),new LinearLayout.LayoutParams(0,-2,1));
        boolean all=!shown.isEmpty()&&picked.size()==shown.size();
        shelfTools.addView(Ui.link(this,all?"取消全选":"全选",()->{
            picked.clear();if(!all)for(Catalog.Item it:shown)picked.add(Store.itemKey(it));
            shelfBar();refresh();
        }));
        Button remove=Ui.soft(this,"删除",()->{
            Set<String> ids=new LinkedHashSet<>(picked);
            UiDialog.confirm(this,"从片库移除 "+ids.size()+" 项？","仅取消收藏，不会删除观看记录或离线视频。","取消","删除",()->{
                int removed=store.removeFavorites(ids);
                shelfManaging=false;picked.clear();library=new Library(store);filterShelf();
                Ui.toast(this,"已移除 "+removed+" 项");
            });
        });
        remove.setEnabled(!picked.isEmpty());remove.setAlpha(picked.isEmpty()?.4f:1f);shelfTools.addView(remove);
    }
    private void saved(String key){
        pushBack();reset(key);library=new Library(store);
        if(key.equals("favorites")){
            HorizontalScrollView scroll=new HorizontalScrollView(this);scroll.setHorizontalScrollBarEnabled(false);
            LinearLayout tabs=Ui.row(this);
            for(int n=0;n<Library.TABS.length;n++){
                final int choice=n;
                tabs.addView(Ui.chipOutline(this,Library.TABS[n],n==shelfTab,()->{
                    if(shelfTab!=choice)picked.clear();shelfTab=choice;
                    for(int k=0;k<tabs.getChildCount();k++)tabs.getChildAt(k).setSelected(k==choice);
                    filterShelf();
                }));
            }
            scroll.addView(tabs);content.addView(scroll);shelfTools=Ui.row(this);content.addView(shelfTools);createGrid();filterShelf();checkShelf(false);
        }else{
            historyTools=Ui.row(this);content.addView(historyTools);
            createGrid();reloadHistory();
        }
        focusGrid();
    }
    private void filterShelf(){
        items.clear();shown.clear();items.addAll(store.items("favorites"));
        for(Catalog.Item it:items)if(shelfTab==0||library.state(it)==shelfTab||shelfTab==4&&library.behind(it))shown.add(it);
        if(emptyTitle!=null)emptyTitle.setText(shelfTab==0?"片库还是空的":"暂无「"+Library.TABS[shelfTab]+"」影片");
        shelfBar();status.setText(shelfSession!=null?"正在检查片库更新":shelfTab==4?"仅显示最新集数超过观看记录的在追剧集":"长按影片修改追剧状态");
        refresh();
    }
    private Probe.Session shelfSession;
    private void cancelShelf(){
        if(shelfSession!=null)shelfSession.cancel();
        shelfSession=null;
    }
    private void checkShelf(boolean manual){
        if(shelfSession!=null)return;
        final int ticket=generation;
        List<Catalog.Item> queue=ShelfUpdates.pending(store,manual,System.currentTimeMillis());
        if(queue.isEmpty()){
            if(manual)Ui.toast(this,"没有可检查的剧集，请确认片源已启用且未标记看完");
            return;
        }
        Probe.Session session=new Probe.Session();shelfSession=session;
        shelfBar();status.setText("正在检查片库更新 · 共 "+queue.size()+" 项");
        tasks.add(workers.submit(()->{
            int[] accepted={0};
            for(Catalog.Item it:queue){
                if(session.cancelled()||Thread.currentThread().isInterrupted())return;
                long start=System.currentTimeMillis();
                String latest=ShelfUpdates.fetch(it,session);
                runOnUiThread(()->{
                    if(!current(ticket)||shelfSession!=session)return;
                    if(ShelfUpdates.apply(store,it,latest,start,manual)){
                        accepted[0]++;
                        library=new Library(store);
                        if(shelfTab==4)filterShelf();else refresh();
                    }
                });
            }
            runOnUiThread(()->{
                if(!current(ticket)||shelfSession!=session)return;
                cancelShelf();shelfBar();
                int missing=queue.size()-accepted[0];
                status.setText("已核实 "+accepted[0]+" 项"+(missing==0?"":" · "+missing+" 项未确认，保留原进度"));
            });
        }));
    }
    private void bindSaved(LinearLayout card,Catalog.Item it){
        boolean history=page.equals("history");
        TextView sub=(TextView)card.getChildAt(2);
        sub.setLines(2);sub.setText(history?library.historyText(it,false):library.shelfText(it));
        TextView title=(TextView)card.getChildAt(1);
        if(!it.live&&!it.url.isEmpty())Ui.filmTitle(title,Catalog.seriesTitle(it));
        if(!history){
            FrameLayout poster=(FrameLayout)card.getChildAt(0);
            View previous=poster.findViewWithTag("shelfCheck");if(previous!=null)poster.removeView(previous);
            View badge=poster.findViewWithTag("newEpisodes");
            if(badge!=null)poster.removeView(badge);
            if(!shelfManaging&&library.behind(it)){
                TextView tag=Ui.label(this,"有新集",11,Ui.ON_ACCENT);
                tag.setTag("newEpisodes");tag.setBackground(Ui.shape(Ui.ACCENT,0,9));
                tag.setPadding(d(7),d(3),d(7),d(3));
                FrameLayout.LayoutParams badgeLp=new FrameLayout.LayoutParams(-2,-2,Gravity.START|Gravity.TOP);
                badgeLp.setMargins(d(6),d(6),0,0);poster.addView(tag,badgeLp);
            }
            boolean checked=picked.contains(Store.itemKey(it));
            if(shelfManaging){
                ImageView mark=Ui.selectionMark(this,checked);mark.setTag("shelfCheck");
                FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(d(26),d(26),Gravity.START|Gravity.TOP);
                lp.setMargins(d(7),d(7),d(7),0);poster.addView(mark,lp);
                card.setContentDescription((checked?"已选中，":"未选中，")+it.title);
            }
            card.setAlpha(shelfManaging&&!checked?.7f:1f);return;
        }
        FrameLayout art=(FrameLayout)card.getChildAt(0);
        ProgressBar progress=art.findViewWithTag("played");
        if(progress==null){
            progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
            progress.setTag("played");progress.setMax(100);progress.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
            progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x9952656b));
            art.addView(progress,new FrameLayout.LayoutParams(-1,d(6),Gravity.BOTTOM));
        }
        int value=library.percent(it);
        progress.setVisibility(value<0?View.GONE:View.VISIBLE);progress.setProgress(Math.max(0,value));
        TextView badge=(TextView)art.getChildAt(2);
        int count=library.groups.get(Library.key(it)).size();
        if(!picked.isEmpty()||count>1){
            badge.setVisibility(View.VISIBLE);
            badge.setText(picked.isEmpty()?count+" 条":picked.contains(Library.key(it))?"✓ 已选":"未选");
        }
        card.setAlpha(!picked.isEmpty()&&!picked.contains(Library.key(it))?.62f:1f);
    }
    private void historyGroup(Catalog.Item it){
        List<Catalog.Item> group=library.groups.get(Library.key(it));
        if(group.size()==1){open(it);return;}
        String[] labels=new String[group.size()];
        for(int i=0;i<labels.length;i++)labels[i]=library.historyText(group.get(i),true);
        UiDialog.list(this,Catalog.seriesTitle(it),labels,-1,n->open(group.get(n)));
    }
    private void deleteFromGroup(Catalog.Item it){
        List<Catalog.Item> group=library.groups.get(Library.key(it));
        if(group.size()==1){confirmDeleteHistory(it);return;}
        String[] labels=new String[group.size()];
        for(int i=0;i<labels.length;i++)labels[i]=library.historyText(group.get(i),true);
        UiDialog.list(this,"选择要删除的单集记录",labels,-1,n->confirmDeleteHistory(group.get(n)));
    }
    private void togglePicked(Catalog.Item it){
        String key=Library.key(it);if(!picked.add(key))picked.remove(key);
        historyBar();refresh();
    }
    private boolean cancelPicking(){
        if(shelfManaging){shelfManaging=false;picked.clear();shelfBar();refresh();return true;}
        if(picked.isEmpty())return false;
        picked.clear();historyBar();refresh();return true;
    }
    private void historyBar(){
        historyTools.removeAllViews();
        if(picked.isEmpty()){
            historyTools.addView(Ui.label(this,"共 "+library.details.size()+" 条",14,Ui.MUTED),new LinearLayout.LayoutParams(0,-2,1));
            if(!shown.isEmpty()){
                Button clear=Ui.link(this,"清空记录",this::confirmClearHistory);clear.setTextColor(Ui.BAD);historyTools.addView(clear);
            }
            status.setText("点按查看 · 长按多选");
        }else{
            historyTools.addView(Ui.link(this,"取消",this::cancelPicking));
            historyTools.addView(Ui.label(this,"已选 "+picked.size()+" 项",14,Ui.ACCENT_DEEP),new LinearLayout.LayoutParams(0,-2,1));
            if(picked.size()==1){
                Catalog.Item first=library.groups.get(picked.iterator().next()).get(0);
                historyTools.addView(Ui.link(this,store.favorite(first)?"取消收藏":"收藏",()->{
                    store.toggleFavorite(first);cancelPicking();Ui.toast(this,"已更新片库");
                }));
            }
            Button remove=Ui.link(this,"删除",this::deletePicked);remove.setTextColor(Ui.BAD);historyTools.addView(remove);
            status.setText("选中剧集卡片将包含本剧全部观看记录");
        }
    }
    private void deletePicked(){
        Set<String> urls=new HashSet<>();
        for(String key:picked)for(Catalog.Item it:library.groups.get(key))urls.add(it.url);
        UiDialog.confirm(this,"删除 "+urls.size()+" 条观看记录？","将移除选中卡片下所有单集记录及续播进度。收藏和下载不受影响。","取消","删除",()->{
            store.deleteEpisodes(urls);reloadHistory();
        });
    }
    /**
     * 清空全部观看记录。
     *
     * 不可逆操作，所以焦点落在「继续浏览」上 —— 遥控器按一次 OK 不该直接清空。
     */
    private void confirmClearHistory(){
        int count=store.array("history").length();
        if(count==0){Ui.toast(this,"没有可清空的观看记录");return;}
        UiDialog.confirm(this,"清空全部观看记录？","将删除 "+count+" 条观看记录及对应的续播进度，此操作不可撤销。","继续浏览","清空",()->{store.clearHistory();reloadHistory();Ui.toast(this,"观看记录已清空");});
    }
    /** 重新载入观看记录页的数据（删除/清空后调用，保持当前滚动位置） */
    private void reloadHistory(){
        picked.clear();library=new Library(store);
        items.clear();shown.clear();items.addAll(library.heads());shown.addAll(items);historyBar();refresh();
    }
    /**
     * 删除一条观看记录。
     *
     * 同样不可逆（安卓上没有撤销通道），焦点落在「继续浏览」。
     */
    private void confirmDeleteHistory(Catalog.Item item){
        UiDialog.confirm(this,"删除这条观看记录？","「"+item.title+"」将从观看记录中移除，此操作不可撤销。","继续浏览","删除",()->{
            store.removeHistory(item.url);reloadHistory();Ui.toast(this,"已删除该记录");
        });
    }
    private void open(Catalog.Item item){
        if(!item.live&&(page.equals("favorites")||page.equals("history"))){
            detail(item);return;
        }
        if(!item.url.isEmpty()){
            if(item.live&&page.equals("live")){play(new ArrayList<>(shown),Math.max(0,shown.indexOf(item)));return;}
            if(item.live){play(Collections.singletonList(item),0);return;}
            // 点播的观看记录里只存了「看过的那一集」。直接播它的话，播放页只有一集，
            // 遥控器按「下一集」只会得到「没有更多剧集」—— 从推荐/搜索进去反而有全集，
            // 因为那条路会经过详情页，详情页会重新拉一次剧集列表。
            // 这里同样按需重新拉一次，拿到全集再进播放页。
            if(!item.source.isEmpty()){openSeries(item);return;}
            play(Collections.singletonList(item),0);return;
        }
        if(item.source.isEmpty()){namedSearch(item.title);return;}
        // 搜索聚合出的同名影片把全部片源带进详情页，由详情页内的片源行直接切换，不再弹窗二次选择
        List<Catalog.Item> choices=grouped.get(SearchTools.key(item));
        if(page.equals("vod")&&choices!=null&&!choices.isEmpty())detail(choices.get(0),choices);else detail(item,choices);
    }
    /**
     * 从观看记录打开一部剧：按需重新拉一次该片的剧集列表，拿到全集再进播放页。
     *
     * 新记录带 vodId（剧的编号），直接按 id 取全集；
     * 2.0.21 之前记下的老记录没有 vodId，只能按片名搜一次再取全集 ——
     * 记录里的标题是「片名 · 第几集」，片名取第一个「 · 」之前的部分。
     *
     * 拉不到就退回只播这一集：源临时挂了也不能连片子都打不开。
     */
    private void openSeries(Catalog.Item item){
        final String series=Catalog.seriesTitle(item);
        status.setText("正在加载「"+series+"」的剧集…");
        tasks.add(workers.submit(()->{
            List<Catalog.Item> episodes=new ArrayList<>();
            try{
                String id=item.vodId;
                if(id.isEmpty()){
                    // 老记录没有 vodId：按片名搜一次，挑片名最接近的一部
                    List<Catalog.Item> found=Catalog.search(Net.get(cmsUrl(item.source,"videolist","wd",series)),item.source,item.sourceName);
                    if(found.isEmpty())throw new IOException("没有搜到「"+series+"」");
                    Catalog.Item best=found.get(0);
                    for(Catalog.Item candidate:found)if(Catalog.titleKey(candidate.title).equals(Catalog.titleKey(series))){best=candidate;break;}
                    id=best.vodId;
                }
                String json=Net.get(cmsUrl(item.source,"videolist","ids",id));
                for(List<Catalog.Item> list:Catalog.episodes(json,item.source,item.sourceName).values()){episodes=list;break;}
            }catch(Exception e){android.util.Log.w("LibreTV-Net","Episode lookup failed: "+e.getClass().getSimpleName());}
            final List<Catalog.Item> resolved=episodes;
            runOnUiThread(()->{
                if(resolved.isEmpty()){Ui.toast(this,"没取到这部剧的剧集列表，先看这一集");play(Collections.singletonList(item),0);return;}
                int at=-1;
                for(int n=0;n<resolved.size();n++)if(resolved.get(n).url.equals(item.url)){at=n;break;}
                // 地址对不上（源换过播放地址）就退一步按集名匹配，还不行才从第一集开始
                if(at<0){String episode=Catalog.episodeTitle(item);for(int n=0;n<resolved.size();n++)if(resolved.get(n).title.endsWith(episode)){at=n;break;}}
                if(at<0)at=0;
                play(resolved,at);
            });
        }));
    }
    private void detail(Catalog.Item item){detail(item,null);}
    private void detail(Catalog.Item item,List<Catalog.Item> choices){
        Intent intent=new Intent(this,DetailActivity.class).putExtra("item",item.json().toString());
        if(choices!=null&&choices.size()>1){JSONArray array=new JSONArray();for(Catalog.Item choice:choices)array.put(choice.json());intent.putExtra("choices",array.toString());}
        startActivity(intent);
    }
    private void episodeList(String title,List<Catalog.Item> episodes){String[] labels=new String[episodes.size()];for(int n=0;n<labels.length;n++)labels[n]=episodes.get(n).title;UiDialog.list(this,title+" · 选集",labels,-1,p->play(episodes,p));}
    private void play(List<Catalog.Item> media,int at){Playback.open(this,media,at);}
    private void itemMenu(Catalog.Item item){if(shelfManaging){toggleShelf(item);return;}if(item.source.isEmpty()&&item.url.isEmpty()){open(item);return;}
        if(page.equals("vod")){
            UiDialog.list(this,item.title,new String[]{"打开",store.favorite(item)?"取消收藏":"加入收藏","抽检可用源 · 请求首集片段"},-1,n->{
                if(n==0)open(item);
                else if(n==1){store.toggleFavorite(item);Ui.toast(this,"收藏已更新");}
                else sampleSources(item);
            });return;
        }
        if(page.equals("favorites")){
            UiDialog.list(this,item.title,new String[]{"打开","正在追","想看","已看完","取消收藏"},library.state(item),n->{
                if(n==0){open(item);return;}
                if(n==4)store.toggleFavorite(item);else Library.patch(store,item,n,null,0);
                library=new Library(store);filterShelf();
            });return;
        }
        if(page.equals("history")){
            if(Ui.tv(this))UiDialog.list(this,item.title,new String[]{"查看记录","多选","删除单条记录",store.favorite(item)?"取消收藏":"加入收藏"},-1,n->{
                if(n==0)historyGroup(item);else if(n==1)togglePicked(item);else if(n==2)deleteFromGroup(item);else store.toggleFavorite(item);
            });
            else togglePicked(item);
            return;
        }
        UiDialog.list(this,item.title,new String[]{"打开",store.favorite(item)?"取消收藏":"加入收藏"},-1,n->{if(n==0)open(item);else{store.toggleFavorite(item);Ui.toast(this,"收藏已更新");refresh();}});}
    @Override public boolean onKeyDown(int key,KeyEvent e){if(key==KeyEvent.KEYCODE_MENU&&list!=null&&list.getSelectedItemPosition()>=0&&list.getSelectedItemPosition()<shown.size()){itemMenu(shown.get(list.getSelectedItemPosition()));return true;}return super.onKeyDown(key,e);}
    private void sources(){
        pushBack();reset("sources");JSONArray array=store.array("sources");JSONObject health=store.object("source-health");content.addView(Ui.heading(this,"点播 "+sourcesOf("vod").size()+" 个启用 · 电视 "+sourcesOf("live").size()+" 个订阅"));LinearLayout tools=Ui.row(this);tools.setPadding(0,d(12),0,d(16));tools.addView(Ui.primary(this,"全部测活",()->ProbeActivity.launch(this,"sources")));tools.addView(new View(this),new LinearLayout.LayoutParams(d(8),1));tools.addView(Ui.soft(this,"添加源",()->editSource(-1)));tools.addView(new View(this),new LinearLayout.LayoutParams(d(8),1));tools.addView(Ui.soft(this,"导入导出",this::transfer));HorizontalScrollView scroll=new HorizontalScrollView(this);scroll.setHorizontalScrollBarEnabled(false);scroll.setTag("h:sourceTools");scroll.addView(tools);content.addView(scroll);ListView rows=new ListView(this);rows.setDivider(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));rows.setDividerHeight(Ui.dp(this,8));rows.setAdapter(new BaseAdapter(){public int getCount(){return array.length();}public Object getItem(int n){return array.optJSONObject(n);}public long getItemId(int n){return n;}
            public View getView(int at,View old,ViewGroup parent){JSONObject source=array.optJSONObject(at);JSONObject result=health.optJSONObject(source.optString("url"));LinearLayout card=Ui.panel(MainActivity.this);LinearLayout line=Ui.row(MainActivity.this);TextView name=Ui.label(MainActivity.this,source.optString("name"),17,Ui.TEXT);line.addView(name,new LinearLayout.LayoutParams(0,-2,1));line.addView(Ui.soft(MainActivity.this,source.optBoolean("enabled",true)?"已启用":"已停用",()->{try{source.put("enabled",!source.optBoolean("enabled",true));store.put("sources",array);sources();}catch(Exception ignored){}}));card.addView(line);String state=result==null?"未检测":result.optBoolean("ok")?"可连接 · "+result.optLong("millis")+" ms":"连接异常 · "+result.optString("error");card.addView(Ui.label(MainActivity.this,(source.optString("type").equals("live")?"直播 M3U":"点播 CMS")+"  ·  "+state,13,result==null?Ui.MUTED:result.optBoolean("ok")?Ui.ACCENT:Ui.BAD));card.addView(Ui.gap(MainActivity.this,8));TextView address=Ui.label(MainActivity.this,source.optString("url"),11,Ui.MUTED);address.setMaxLines(1);address.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);card.addView(address);LinearLayout actions=Ui.row(MainActivity.this);actions.setPadding(0,d(12),0,0);
            actions.addView(Ui.soft(MainActivity.this,"编辑",()->editSource(at)),new LinearLayout.LayoutParams(0,d(44),1));
            actions.addView(new View(MainActivity.this),new LinearLayout.LayoutParams(d(10),1));
            actions.addView(Ui.soft(MainActivity.this,"更多",()->sourceOptions(at)),new LinearLayout.LayoutParams(0,d(44),1));card.addView(actions);return card;}});content.addView(rows,new LinearLayout.LayoutParams(-1,0,1));status.setText("停用的源不会参与搜索、推荐或直播列表");
    }
    private void sourceOptions(int at){JSONObject source=store.array("sources").optJSONObject(at);if(source==null)return;UiDialog.list(this,source.optString("name"),new String[]{"测试可用性","编辑","删除"},-1,n->{if(n==0)testSource(source);else if(n==1)editSource(at);else UiDialog.confirm(this,"删除这个源？","删除后该源不再参与搜索与直播，可以随时重新添加。","取消","删除",()->{JSONArray a=store.array("sources"),next=new JSONArray();for(int k=0;k<a.length();k++)if(k!=at)next.put(a.optJSONObject(k));store.put("sources",next);
            // 官方源被用户删除后不再自动加回；用户自己添加的源不受影响
            if(source.optBoolean("official",false))OfficialSources.dismiss(store,source.optString("type"),source.optString("url"));
            sources();});});}
    private void editSource(int at){
        JSONArray array=store.array("sources");JSONObject old=at>=0?array.optJSONObject(at):null;
        LinearLayout fields=Ui.column(this);int p=Ui.dp(this,18);fields.setPadding(p,p,p,p);EditText name=Ui.input(this,"源名称"),url=Ui.input(this,"https://…（M3U 列表或 CMS API）");url.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        // 类型选择也用胶囊，不用系统 Spinner
        final int[] typeIndex={0};final LinearLayout typeRow=Ui.row(this);
        Button live=Ui.chipOutline(this,"直播 M3U",true,()->{typeIndex[0]=0;markChip(typeRow,0);});
        Button vod=Ui.chipOutline(this,"点播 CMS",false,()->{typeIndex[0]=1;markChip(typeRow,1);});
        typeRow.addView(live);typeRow.addView(vod);
        fields.addView(Ui.label(this,"类型",13,Ui.MUTED));fields.addView(Ui.gap(this,8));HorizontalScrollView types=new HorizontalScrollView(this);types.setHorizontalScrollBarEnabled(false);types.addView(typeRow);fields.addView(types);fields.addView(Ui.gap(this,12));fields.addView(name);fields.addView(Ui.gap(this,10));fields.addView(url);
        if(old!=null){name.setText(old.optString("name"));url.setText(old.optString("url"));if(old.optString("type").equals("vod")){typeIndex[0]=1;markChip(typeRow,1);}}
        UiDialog.form(this,at<0?"添加源":"编辑源",fields,"取消","保存",()->{String address=Catalog.httpUrl(url.getText().toString(),null);if(address==null){url.setError("请输入有效的 HTTP/HTTPS 地址");return false;}try{JSONObject item=new JSONObject().put("name",name.getText().toString().trim().isEmpty()?"自定义源":name.getText().toString().trim()).put("url",address).put("type",typeIndex[0]==0?"live":"vod");if(at>=0)array.put(at,item);else array.put(item);store.put("sources",array);sources();return true;}catch(Exception e){Ui.message(this,error(e));return false;}});
    }
    private void testSource(JSONObject source){Ui.toast(this,"正在检测…");int token=generation;tasks.add(workers.submit(()->{Probe.Session session=new Probe.Session();Catalog.Item item=new Catalog.Item();item.title=source.optString("name");item.source=source.optString("url");item.live=source.optString("type").equals("live");item.url=item.live?item.source:cmsUrl(item.source,"videolist",null,null);Probe.Result result=session.check(item,true);session.cancel();runOnUiThread(()->{JSONObject health=store.object("source-health");try{health.put(item.source,result.json());store.putObject("source-health",health);}catch(Exception ignored){}if(!current(token))return;if(page.equals("sources"))sources();Ui.message(this,result.ok?"可连接 · "+result.count+" 项 · "+result.millis+" ms":"检测失败："+result.error);});}));}
    private void transfer(){UiDialog.list(this,"本地备份与迁移",new String[]{"仅导入片源","导出完整备份","恢复完整备份"},-1,n->{Intent intent=n!=1?new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE):new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"Shiguang-backup.json");startActivityForResult(intent,n==0?21:n==1?22:23);});}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==1500){if(result==RESULT_OK)recreate();return;}if(result!=RESULT_OK||data==null||data.getData()==null)return;try{
        if(request==22){byte[] payload=store.backup().toString(2).getBytes("UTF-8");
            if(payload.length>16*1024*1024)throw new IOException("备份超过 16 MB");
            try(OutputStream out=getContentResolver().openOutputStream(data.getData(),"wt")){out.write(payload);}
            Ui.toast(this,"已导出配置");}
        else if(request==21||request==23){ByteArrayOutputStream out=new ByteArrayOutputStream();try(InputStream in=getContentResolver().openInputStream(data.getData())){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>16*1024*1024)throw new IOException("配置超过 16 MB");out.write(b,0,n);}}JSONObject j=new JSONObject(out.toString("UTF-8"));JSONArray imported=new JSONArray();appendSources(imported,j.optJSONArray("sources"),"vod");appendSources(imported,j.optJSONArray("liveSources"),"live");JSONObject settings=j.optJSONObject("settings");JSONObject desktop=j.optJSONObject("data");if(desktop!=null&&desktop.optString("libretv-settings").length()>0){JSONObject wrapped=new JSONObject(desktop.optString("libretv-settings"));settings=wrapped.optJSONObject("state");}if(settings!=null){appendSources(imported,settings.optJSONArray("customAPIs"),"vod");appendSources(imported,settings.optJSONArray("liveSubscriptions"),"live");}boolean full=request==23;if(full&&!Rules.backup(j))throw new IOException("请选择完整的应用备份");if(imported.length()==0&&!full)throw new IOException("配置中没有有效的源");UiDialog.confirm(this,"导入 "+imported.length()+" 个源？",full?"将替换片源、收藏、观看记录、搜索记录（如有）、进度和偏好，建议先导出备份。":"仅替换片源，保留收藏和记录。","取消","导入",()->{if(full){
                if(store.restore(j))recreate();else Ui.message(this,"备份无效，未修改现有数据");
            }else{store.put("sources",imported);sources();}});}
    }catch(Exception e){Ui.message(this,"操作失败："+error(e));}}
    private void appendSources(JSONArray out,JSONArray sources,String fallback)throws JSONException{if(sources==null)return;for(int n=0;n<sources.length();n++){JSONObject s=sources.optJSONObject(n);if(s==null||Catalog.httpUrl(s.optString("url"),null)==null)continue;String type=s.optString("type",fallback);out.put(new JSONObject().put("name",s.optString("name","导入的源")).put("url",s.optString("url")).put("type",type.equals("live")?"live":"vod").put("enabled",s.optBoolean("enabled",true)));}}
    private void about(){LinearLayout body=Ui.column(this);body.addView(Ui.label(this,"影小星 · 非官方 LibreTV 客户端\n手机触屏 / Android TV 遥控器通用\n最低 Android 5.0，Android 8.0 及以上自动使用系统证书库\n\n支持 HTTP/HTTPS M3U、Apple CMS JSON 和原生 HLS/MP4 播放。解码能力取决于设备，不支持网页解析及 Spider 引擎。\n\n基于 wangshaojie/LibreTV-App 2.0.24 修改\n影小星 "+BuildConfig.VERSION_NAME+" · 2026-12-25\n上游：LibreSpark/LibreTV\n许可：AGPL-3.0-or-later\n原生 Android 端：2026-10-25\n本软件按原样提供，不作担保。本修改版源码随安装包另附。",14,Ui.MUTED));
        UiDialog.custom(this,getString(R.string.app_name)+" "+BuildConfig.VERSION_NAME,body,"源码与许可",()->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/BuZhiYuCi/YingXiaoXing")));}catch(ActivityNotFoundException e){Ui.message(this,"此设备未安装浏览器，请用手机或电脑访问：\nhttps://github.com/BuZhiYuCi/YingXiaoXing");}});}
    private String error(Exception e){return Net.brief(e);}
    @Override protected void onPause(){
        inFront=false;cancelShelf();
        if(sampling!=null&&status!=null)status.setText("抽检已暂停 · 长按可手动测源");
        cancelSamples();super.onPause();
    }
    @Override protected void onResume(){super.onResume();inFront=true;if(store==null)return;
        ShelfJob.configure(this,store);
        if(store.object("preferences").optBoolean("incognito"))sessionTitles.clear();channelHealth=store.object("channel-health");
        // 这些页面会因为数据变化（收藏、源状态）需要重建；重建后由快照把滚动位置和焦点还原回去
        if(page.equals("home")&&recentSearch==null&&query!=null&&query.length()==0&&homeCount!=lastViewed())home();
        else if(page.equals("favorites")||page.equals("history"))saved(page);else if(page.equals("sources"))sources();else if(page.equals("my"))mine();else if(page.equals("live")){
            List<Catalog.Item> all=new ArrayList<>();
            for(Catalog.Item it:items){all.add(it);all.addAll(it.tvRoutes);}
            items.clear();items.addAll(Television.merge(Collections.singletonList(all),channelHealth));filter();
        }}
    private void restorePage(Bundle saved){if(saved==null){home();return;}String next=saved.getString("page","home");String term=saved.getString("query","");if(next.equals("vod")){vod();query.setText(term);if(!term.isEmpty())searchVod();}else if(next.equals("live")){restoreLiveIndex=saved.getInt("liveSource",0);restoreGroup=saved.getString("group","");live();query.setText(term);}else if(next.equals("sources")){backStack.push("my");backStack.push("settings");sources();}else if(next.equals("settings")){backStack.push("my");settings();}else if(next.equals("my"))mine();else if(next.equals("history")||next.equals("favorites"))saved(next);else if(next.startsWith("catalog"))browse(saved.getString("catalogType","movie"),saved.getString("catalogTag","热门"));else home();}
    @Override protected void onSaveInstanceState(Bundle out){out.putString("page",page);out.putString("query",query==null?"":query.getText().toString());out.putString("group",group);out.putInt("liveSource",liveSourceIndex);out.putString("catalogType",catalogType);out.putString("catalogTag",catalogTag);super.onSaveInstanceState(out);}
    /**
     * 返回键：一级页面退出应用，其余情况按返回栈回上一级。
     *
     * 退出弹框的焦点默认落在「继续浏览」而不是「退出」——
     * 遥控器按一次 OK 就退出应用是最危险的一种默认，破坏性操作必须由用户主动选。
     */
    @Override public void onBackPressed(){
        if(cancelPicking())return;
        if(closeSearches())return;
        if(!backStack.isEmpty()){String target=backStack.pop();goTo(target);return;}
        if(page.equals("settings")){mine();return;}if(!page.equals("home")){goTo("home");return;}
        UiDialog.confirm(this,"退出影小星？","退出后将停止记录播放进度，正在播放的内容会中断。","继续浏览","退出应用",this::finish,true);
    }
    @Override protected void onDestroy(){cancelShelf();cancelGuide();generation++;cancelHints();cancelSamples();workers.shutdownNow();super.onDestroy();}

    /**
     * 电视端把初始焦点放在左侧导航，而不是搜索框。
     *
     * 必须等窗口真正拿到焦点才能 requestFocus —— onCreate / onResume 阶段窗口还没 focus，
     * 请求会被系统忽略，结果焦点落到搜索框上，软键盘随即弹出，
     * 电视屏幕下半被键盘面板盖住，用户第一眼看到的是一片灰。
     *
     * 从详情页返回时也会走到这里，但位置恢复（restoreSnapshot）在下一帧执行，
     * 会把焦点重新放回原来那张卡片 —— 返回后仍然停在离开前的那一屏。
     */
    @Override public void onWindowFocusChanged(boolean hasFocus){
        super.onWindowFocusChanged(hasFocus);
        if(!hasFocus||!Ui.tv(this)||focusInitialized)return;
        focusInitialized=true;
        // 初始焦点要落在左侧导航，而不是搜索框。
        //
        // 系统按几何位置挑初始焦点：搜索框在顶栏（y 更小），导航项在侧栏（y 更大），
        // 所以搜索框总是先被选中。遥控器用户开机看到的却是「焦点在搜索框」，
        // 按 DOWN 没反应（单行输入框不换行），再按才莫名其妙跳到侧栏 —— 非常别扭。
        //
        // 这里延后几拍把焦点夺回导航栏；EditText 在布局过程中还会再次 requestFocus，
        // 所以要分几次试，并且只在焦点确实还停在搜索框时才抢，
        // 否则会把用户已经移走的焦点又拽回来。
        for(int i=0;i<4;i++)getWindow().getDecorView().postDelayed(()->{
            Button home=navigation.get("home");
            if(home==null)return;
            View current=getCurrentFocus();
            if(current==null||current==query)home.requestFocus();
        },220+i*260);
    }
}
