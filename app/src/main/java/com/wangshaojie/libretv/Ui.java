package com.wangshaojie.libretv;
import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.os.Build;
import android.view.*;
import android.widget.*;

/** 影小星：按系统主题、屏幕密度统一色彩和曲率。 */
final class Ui {
    static int BG,SURFACE,CARD,CHIP,LINE,TEXT,MUTED,FAINT,ACCENT,ACCENT_LIGHT,ACCENT_DEEP,ACCENT_SOFT,
        ON_ACCENT,RATING,WARN,BAD,DARK=0xff0c1019,DARK_CARD=0xff1c2330;
    static boolean night;
    private static float density=1f;
    static final String[] TONES={"拾光青","星空蓝","鸢尾紫","玫瑰粉","琥珀橙","松林绿","星轨蓝"};
    // Day accent, deep, tint; night accent, deep, tint; banner start.
    static final int[][] INKS={
        {0xff00866f,0xff007762,0xffdaf7ef,0xff37e0ba,0xff69edd2,0xff153d3c,0xff112b3b},
        {0xff2166c2,0xff1553ab,0xffdfecff,0xff86bfff,0xffb1d5ff,0xff193354,0xff102848},
        {0xff6743c1,0xff5833ab,0xffede6ff,0xffbba0ff,0xffd0bfff,0xff372958,0xff241748},
        {0xffbb376a,0xffa12657,0xffffe3ef,0xffff95c0,0xffffb6d3,0xff50263c,0xff421831},
        {0xffaf4d0b,0xff963e08,0xffffead6,0xffffb36c,0xffffcf98,0xff492e1c,0xff442411},
        {0xff327638,0xff26632d,0xffdff3df,0xff8dda96,0xffaae9b6,0xff1f4029,0xff102f24},
        {0xff3154d9,0xff213cb0,0xffdce9ff,0xff55e4ff,0xff99f3ff,0xff103951,0xff10194d}
    };
    static boolean space;
    static int BANNER,BRAND,BRIGHT,GLOW,VIDEO_TINT;
    static final int STAR=6;
    static { colors(false,STAR); }
    static int tone(int i){return i>=0&&i<TONES.length?i:0;}
    static void palette(Context c,org.json.JSONObject preferences){
        int mode=preferences.optInt("theme");
        density=c.getResources().getDisplayMetrics().density;
        colors(mode==2||(mode!=1&&(c.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES),tone(preferences.optInt("accent",STAR)));
    }
    private static void colors(boolean dark,int index){
        night=dark;space=index==STAR;
        BG=dark?0xff0e1119:0xfffafbfe;
        SURFACE=CARD=dark?0xff1a1f2b:0xffffffff;
        CHIP=dark?0xff242b3b:0xffedf0f6;
        LINE=dark?0xff2a3241:0xffe6eaf2;
        TEXT=dark?0xfff4f6ff:0xff151a28;
        MUTED=dark?0xffa8b2c7:0xff626d82;
        FAINT=dark?0xff8b97ad:0xff737f96;
        if(index==STAR){
            BG=dark?0xff080f20:0xfff3f7ff;
            SURFACE=CARD=dark?0xff121e36:0xffffffff;
            CHIP=dark?0xff1b2b48:0xffe8efff;
            LINE=dark?0xff2b4166:0xffd5e0f9;
            TEXT=dark?0xfff0f7ff:0xff101b3c;
            MUTED=dark?0xffb6c9e9:0xff465881;
            FAINT=dark?0xff94abd1:0xff596d92;
        }
        DARK=index==STAR?0xff080f20:0xff0c1019;
        DARK_CARD=index==STAR?0xff152341:0xff1c2330;
        int[] ink=INKS[index];
        VIDEO_TINT=ink[5];BANNER=ink[6];BRAND=ink[0];BRIGHT=ink[3];GLOW=ink[4];
        ACCENT=dark?ink[3]:ink[0];ACCENT_DEEP=dark?ink[4]:ink[1];
        ACCENT_SOFT=ACCENT_LIGHT=dark?ink[5]:ink[2];
        ON_ACCENT=dark?(index==STAR?0xff031b32:0xff09202a):0xffffffff;
        RATING=WARN=dark?0xffffc777:0xffae5d0d;
        BAD=dark?0xffff9688:0xffce3d50;
    }
    static GradientDrawable glassPanel(Context c){
        GradientDrawable panel=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            night?new int[]{0xe6182b51,0xdf0c1933,0xe21a1a41}:new int[]{0xeaffffff,0xcdebf6ff,0xeaffffff});
        panel.setCornerRadius(dp(c,25));panel.setStroke(Math.max(1,dp(c,1)),night?0x586eabff:0xfaffffff);
        return space?panel:shape(SURFACE,LINE,24);
    }
    static GradientDrawable instrument(Context c,int hue){
        int rgb=hue&0x00ffffff;
        GradientDrawable chip=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{rgb|(night?0x36000000:0x24000000),rgb|0x07000000});
        chip.setCornerRadius(dp(c,14));chip.setStroke(Math.max(1,dp(c,1)),rgb|0x46000000);return chip;
    }
    static StateListDrawable launchButton(int radius){
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed},shape(ACCENT_DEEP,0,radius));
        states.addState(new int[]{android.R.attr.state_focused},shape(ACCENT_DEEP,TEXT,radius));
        GradientDrawable beam=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            night?new int[]{0xff50f3ff,0xff7fb8ff,0xffafa0ff}:new int[]{0xff135eda,0xff4148eb,0xff713bd1});
        beam.setCornerRadius(density*radius);states.addState(new int[]{},beam);return states;
    }
    static TextView sectionTitle(Context c,String title){
        TextView h=heading(c,title);
        GradientDrawable dash=shape(ACCENT,0,3);
        dash.setBounds(0,0,dp(c,4),dp(c,16));h.setCompoundDrawables(dash,null,null,null);
        h.setCompoundDrawablePadding(dp(c,8));return h;
    }
    static int dp(Context c,int n){return Math.round(c.getResources().getDisplayMetrics().density*n);}
    /**
     * 判断是不是电视。
     *
     * 只认系统的 UI_MODE_TYPE_TELEVISION —— 电视装 TV 版、手机装手机版，
     * 界面按各自的形态来排。没有额外的调试开关：调试用的「在电视上强制手机布局」
     * 一旦留在发布包里，电视用户就会看到手机版的底部导航。
     */
    static boolean tv(Context c){return ((UiModeManager)c.getSystemService(Context.UI_MODE_SERVICE)).getCurrentModeType()==Configuration.UI_MODE_TYPE_TELEVISION;}
    static StateListDrawable control(int fill,int press,int radius){
        StateListDrawable s=new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed},shape(press,0,radius));
        s.addState(new int[]{android.R.attr.state_focused},shape(fill,ACCENT,radius));
        s.addState(new int[]{},shape(fill,0,radius));
        return s;
    }
    static GradientDrawable shape(int color,int stroke){return shape(color,stroke,12);}
    static GradientDrawable shape(int color,int stroke,int radiusDp){
        GradientDrawable d=new GradientDrawable();
        d.setColor(color);d.setCornerRadius(density*radiusDp);
        if(stroke!=0)d.setStroke(Math.max(1,Math.round(density*.65f)),stroke);
        return d;
    }
    /** Software canvases do not implement ViewOutlineProvider clipping. */
    static class RoundedFrame extends FrameLayout {
        private final android.graphics.Path mask=new android.graphics.Path();
        private final int radius;
        public RoundedFrame(Context c){this(c,12);}
        RoundedFrame(Context c,int r){super(c);radius=dp(c,r);clipRound(this,r);}
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            super.onSizeChanged(w,h,oldW,oldH);mask.reset();
            mask.addRoundRect(0,0,w,h,radius,radius,android.graphics.Path.Direction.CW);
        }
        @Override public void draw(android.graphics.Canvas canvas){
            if(canvas.isHardwareAccelerated()){super.draw(canvas);return;}
            int keep=canvas.save();canvas.clipPath(mask);super.draw(canvas);canvas.restoreToCount(keep);
        }
    }
    static void clipRound(final View v,int radiusDp){
        if(radiusDp<=0){v.setClipToOutline(false);return;}
        final int radius=dp(v.getContext(),radiusDp);
        v.setOutlineProvider(new ViewOutlineProvider(){
            public void getOutline(View view,android.graphics.Outline o){o.setRoundRect(0,0,view.getWidth(),view.getHeight(),radius);}
        });v.setClipToOutline(true);
    }
    static void elevate(View v,float amount){v.setElevation(amount*density);}
    static GradientDrawable fade(Context c,GradientDrawable.Orientation o,int from,int to){return new GradientDrawable(o,new int[]{from,to});}
    static GradientDrawable pill(Context c,int color){return shape(color,0,40);}
    static GradientDrawable circle(int color){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setShape(GradientDrawable.OVAL);return d;}
    static GradientDrawable glass(int fill,int stroke,int radiusDp){return shape(fill,stroke,Math.max(12,radiusDp));}

    /**
     * 播放进度条：3px 细轨道 + 青绿实色已播段。
     *
     * 踩过的坑：
     *   1. 进度条必须是一个 LayerDrawable —— ProgressBar.setProgressDrawable 会从中
     *      挑出 id=android.R.id.progress 的那一层当进度层，其余当背景层。传一个
     *      普通 Drawable 的话，ProgressBar 只会当背景画，水平进度永远画不出来。
     *   2. 两层都得自己画 —— LayerDrawable 的子层会被拉伸到整个 SeekBar 高度
     *      （34dp），直接放 GradientDrawable 会变成一块灰砖。用 setLayerSize 固定
     *      高度也不行，那个方法是 @hide，API 21 上运行期直接 NoSuchMethodError。
     *      所以轨道和色条都在自己的 draw() 里按「垂直居中 + 固定 3px」画。
     *   3. 色条外面套 ClipDrawable —— 水平方向的裁剪交给系统那套 level 机制，
     *      我们不用再自己算进度比例。
     */
    static final class TrackDrawable extends android.graphics.drawable.Drawable{
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int color;private final float heightPx;
        TrackDrawable(int color,float heightPx){this.color=color;this.heightPx=heightPx;}
        @Override public void draw(android.graphics.Canvas canvas){
            android.graphics.Rect b=getBounds();
            if(b.width()<=0||b.height()<=0)return;
            float cy=(b.top+b.bottom)/2f,h=heightPx/2f;
            paint.setShader(null);paint.setColor(color);
            canvas.drawRect(b.left,cy-h,b.right,cy+h,paint);
        }
        @Override protected void onBoundsChange(android.graphics.Rect b){}
        @Override public void setAlpha(int alpha){paint.setAlpha(alpha);}
        @Override public void setColorFilter(android.graphics.ColorFilter colorFilter){paint.setColorFilter(colorFilter);}
        @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }

    /** 已播段：青绿实色条，垂直居中，高度与轨道一致。宽度由外层 ClipDrawable 裁剪。 */
    static final class BarDrawable extends android.graphics.drawable.Drawable{
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int startColor,endColor;private final float heightPx;
        BarDrawable(int startColor,int endColor,float heightPx){this.startColor=startColor;this.endColor=endColor;this.heightPx=heightPx;}
        @Override public void draw(android.graphics.Canvas canvas){
            android.graphics.Rect b=getBounds();
            if(b.width()<=0||b.height()<=0)return;
            float cy=(b.top+b.bottom)/2f,h=heightPx/2f;
            // 扁平化：不再用渐变着色，只画起始色的实色条
            paint.setShader(null);paint.setColor(startColor);
            canvas.drawRect(b.left,cy-h,b.right,cy+h,paint);
        }
        @Override protected void onBoundsChange(android.graphics.Rect b){}
        @Override public void setAlpha(int alpha){paint.setAlpha(alpha);}
        @Override public void setColorFilter(android.graphics.ColorFilter colorFilter){paint.setColorFilter(colorFilter);}
        @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }

    /** 轨道 + 青绿已播段的组合，供 SeekBar 直接用。 */
    static android.graphics.drawable.Drawable progressBar(int trackColor,int startColor,int endColor,int heightPx){
        android.graphics.drawable.ClipDrawable clip=new android.graphics.drawable.ClipDrawable(new BarDrawable(startColor,endColor,heightPx),android.view.Gravity.START,android.graphics.drawable.ClipDrawable.HORIZONTAL);
        LayerDrawable l=new LayerDrawable(new android.graphics.drawable.Drawable[]{new TrackDrawable(trackColor,heightPx),clip});
        l.setId(0,android.R.id.background);l.setId(1,android.R.id.progress);
        return l;
    }
    /**
     * 缓冲指示用的转圈圆环。
     *
     * 不用系统 ProgressBar 的原因：它的 indeterminate 颜色跟着系统主题走，
     * 老电视上浅色主题会变成一个深色圆盘，在深色画面上几乎看不见。
     * 自己画四段递减透明度的圆弧，再把承载它的 View 转起来 —— 颜色、线宽、
     * 透明度都可控，扁平风也统一（转圈本身就是「圆」的语义，不算圆角装饰）。
     */
    public static final class RingDrawable extends android.graphics.drawable.Drawable{
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int color;private final float strokePx;
        RingDrawable(int color,float strokePx){this.color=color;this.strokePx=strokePx;}
        @Override public void draw(android.graphics.Canvas canvas){
            android.graphics.Rect b=getBounds();
            if(b.width()<=0||b.height()<=0)return;
            float r=Math.min(b.width(),b.height())/2f-strokePx/2f;
            if(r<=0)return;
            float cx=b.exactCenterX(),cy=b.exactCenterY();
            paint.setShader(null);paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeWidth(strokePx);paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            // 四段弧，透明度依次递减 —— 看起来就是一圈在转
            for(int i=0;i<4;i++){
                paint.setColor(color);
                paint.setAlpha((int)(255*(1.0-i*0.22)));
                canvas.drawArc(cx-r,cy-r,cx+r,cy+r,i*90f+18f,56f,false,paint);
            }
        }
        @Override protected void onBoundsChange(android.graphics.Rect b){}
        @Override public void setAlpha(int alpha){paint.setAlpha(alpha);}
        @Override public void setColorFilter(android.graphics.ColorFilter colorFilter){paint.setColorFilter(colorFilter);}
        @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }
    static android.graphics.drawable.Drawable grain(final Context c){return null;}
    /**
     * 焦点态：实心淡青块；常态：白卡纯色。
     *
     * 去掉描边之后，「白卡 + 青绿描边」那一套就失效了 —— 焦点必须换成一块
     * 实心的强调色，遥控器移动焦点时才有明确的「我现在停在这里」。
     *
     * 用淡青（ACCENT_LIGHT）而不是深青（ACCENT）做实心底：焦点态的背景上
     * 往往还压着深色文字（卡片标题、菜单项、弹框行），深青底会把文字吃掉，
     * 淡青底上深色文字仍然清晰，焦点也依然一眼可见。
     * 纯图标控件（顶栏图标、侧边导航）另走一档：深青底 + 白色图标。
     */
    static StateListDrawable focus(){StateListDrawable d=new StateListDrawable();for(int state:new int[]{android.R.attr.state_focused,android.R.attr.state_selected,android.R.attr.state_activated,android.R.attr.state_pressed})d.addState(new int[]{state},shape(ACCENT_LIGHT,0,17));d.addState(new int[]{},shape(CARD,0,17));return d;}
    static TextView text(Context c,String value,int size){TextView t=new TextView(c);t.setText(value);t.setTextSize(size);t.setTextColor(TEXT);t.setPadding(dp(c,8),dp(c,8),dp(c,8),dp(c,8));return t;}
    static Button button(Context c,String name,Runnable action){Button b=new Button(c);b.setText(name);b.setTextColor(TEXT);b.setTextSize(15);b.setAllCaps(false);b.setBackground(focus());b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(dp(c,44));b.setPadding(dp(c,14),0,dp(c,14),0);b.setOnClickListener(v->action.run());
        focusable(b,c);plain(b);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(c,48));lp.setMargins(dp(c,3),dp(c,3),dp(c,3),dp(c,3));b.setLayoutParams(lp);return b;}
    /**
     * 焦点能力按端区分。
     *
     * 电视端：系统可能仍处于 touch mode，此时 focusableInTouchMode=false 的控件
     * requestFocus 会静默失败 —— 焦点怎么都抢不到导航栏。所以电视端必须显式允许。
     *
     * 手机端：必须反过来关掉。框架 View.onTouchEvent 在 ACTION_UP 时的逻辑是
     * 「若控件 focusableInTouchMode 且当前没有焦点，就先 requestFocus 抢焦点，
     * 抢到了就不走 performClick」—— 于是第一次点按钮只会让它获得焦点、
     * 不触发点击，用户体感就是「点了没反应」，每个控件都得点两次。
     * 遥控器路径不受影响（按下时按钮早已持有焦点），所以这个问题只在触摸设备上出现。
     */
    static void focusable(View v,Context c){v.setFocusable(true);v.setFocusableInTouchMode(tv(c));}
    /**
     * 去掉 Material 按钮自带的抬升动画。
     *
     * Android 5.0 的 Widget.Material.Button 默认挂 stateListAnimator
     * （anim/button_state_list_anim_material），里面是两组 objectAnimator，
     * 分别动 translationZ 和 elevation。这两个 ObjectAnimator 的目标就是按钮本身，
     * 而它们的 PropertyValuesHolder 通过 JNI 反射调用 setTranslationZ/setElevation。
     *
     * 按钮一旦在动画播放期间被移除或重建，ObjectAnimator 的 target 会变成 null，
     * 反射调用就在 native 层被 check_jni 判定为
     * "JNI DETECTED ERROR IN APPLICATION: obj == null"，
     * 直接 abort 整个进程 —— 在电视上表现为点开详情页立刻闪退。
     *
     * 我们的按钮本来就有自己的焦点态，不需要系统抬升效果，直接关掉最稳。
     */
    private static void plain(Button b){if(Build.VERSION.SDK_INT>=21)b.setStateListAnimator(null);}
    static LinearLayout column(Context c){LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.VERTICAL);return l;}
    static TextView label(Context c,String value,int size,int color){TextView t=text(c,value,size);t.setTextColor(color);t.setPadding(0,0,0,0);return t;}
    static TextView heading(Context c,String value){TextView t=label(c,value,tv(c)?24:19,TEXT);t.setTypeface(null,Typeface.BOLD);return t;}
    static void padding(View v,int n){int p=dp(v.getContext(),n);v.setPadding(p,p,p,p);}
    static View gap(Context c,int height){View v=new View(c);v.setLayoutParams(new LinearLayout.LayoutParams(1,dp(c,height)));return v;}
    static LinearLayout row(Context c){LinearLayout l=new LinearLayout(c);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    static LinearLayout panel(Context c){LinearLayout l=column(c);l.setBackground(shape(SURFACE,0,20));padding(l,16);return l;}
    static ScrollView scroll(Context c,View child){ScrollView s=new ScrollView(c);s.setVerticalScrollBarEnabled(false);s.setFillViewport(true);s.setClipToPadding(false);s.addView(child);return s;}
    /** 主按钮：青绿实心 + 白字；聚焦时加深一档 */
    static Button primary(Context c,String value,Runnable action){Button b=button(c,value,action);b.setTextColor(ON_ACCENT);b.setTypeface(null,Typeface.BOLD);StateListDrawable states=new StateListDrawable();states.addState(new int[]{android.R.attr.state_focused},shape(ACCENT_DEEP,0));states.addState(new int[]{},shape(ACCENT,0));b.setBackground(space?launchButton(14):states);plain(b);return b;}
    /** 次级按钮：常态白块，聚焦实心淡青 */
    static Button outline(Context c,String value,Runnable action){Button b=button(c,value,action);b.setBackground(focus());return b;}
    /** 弱强调按钮：淡青底 + 青绿字，用于「更多」「加载更多」这类轻动作 */
    static Button soft(Context c,String value,Runnable action){Button b=button(c,value,action);b.setTextSize(14);StateListDrawable s=new StateListDrawable();s.addState(new int[]{android.R.attr.state_focused},shape(ACCENT,0));s.addState(new int[]{},shape(ACCENT_SOFT,0));b.setBackground(s);b.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_focused},{-android.R.attr.state_focused}},new int[]{ON_ACCENT,ACCENT_DEEP}));return b;}
    /** 文字按钮：无底色，聚焦时才出现淡青底 —— 用于「更多」这类不该抢戏的次要动作 */
    static Button link(Context c,String value,Runnable action){Button b=button(c,value,action);b.setTextSize(14);b.setPadding(dp(c,12),0,dp(c,12),0);b.setMinHeight(dp(c,36));b.setBackground(linkState());b.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_focused},{-android.R.attr.state_focused}},new int[]{ON_ACCENT,ACCENT_DEEP}));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(c,36));lp.setMargins(dp(c,3),dp(c,3),dp(c,3),dp(c,3));b.setLayoutParams(lp);return b;}
    private static android.graphics.drawable.Drawable linkState(){StateListDrawable s=new StateListDrawable();s.addState(new int[]{android.R.attr.state_focused},shape(ACCENT,0));s.addState(new int[]{},shape(0x00000000,0));return s;}
    /**
     * 左侧导航项：常态透明底灰字，聚焦是深青实色块 + 白字白图标，激活是淡青底。
     *
     * 侧边栏本身是白色卡片，导航项如果常态也带边框，整栏会显得全是框。
     */
    static Button navigation(Context c,String name,String key,Runnable action){Button b=button(c,name,action);b.setBackground(tv(c)?navState():mobileNav(c));b.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_focused},{android.R.attr.state_selected},{-android.R.attr.state_selected}},new int[]{ON_ACCENT,ACCENT_DEEP,MUTED}));final NavIcon icon=new NavIcon(key,dp(c,22));icon.setBounds(0,0,dp(c,22),dp(c,22));b.setTag(icon);if(tv(c)){b.setCompoundDrawables(icon,null,null,null);b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);}else{b.setCompoundDrawables(null,icon,null,null);b.setGravity(Gravity.CENTER);}b.setCompoundDrawablePadding(dp(c,tv(c)?10:5));b.setPadding(dp(c,4),0,dp(c,4),0);b.setTextSize(tv(c)?16:12);
        // 聚焦底是深青实色块，图标必须换成白色才看得见。
        // 颜色在这里显式定死，不依赖 compound drawable 的状态回传 —— 在 Android 5.0 上
        // 有失焦后图标仍是白色的风险。
        b.setOnFocusChangeListener((v,focused)->icon.setColor(focused?ON_ACCENT:(b.isSelected()?ACCENT:MUTED)));return b;}
    /**
     * 标记导航项的激活态。
     *
     * 选中态除了底色与文字，图标也要从灰变青绿 —— 一并在这里处理，
     * 免得图标颜色留在上一次聚焦时留下的白色。
     */
    static void selectNav(Button b,boolean selected){b.setSelected(selected);b.setTypeface(null,selected?Typeface.BOLD:Typeface.NORMAL);Object tag=b.getTag();if(tag instanceof NavIcon)((NavIcon)tag).setColor(b.isFocused()?ON_ACCENT:(selected?ACCENT:MUTED));}
    private static Drawable mobileNav(Context c){
        StateListDrawable s=new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused},shape(ACCENT_DEEP,0,18));
        s.addState(new int[]{android.R.attr.state_pressed},shape(ACCENT_SOFT,0,20));
        s.addState(new int[]{android.R.attr.state_selected},new Drawable(){
            final android.graphics.Paint brush=new android.graphics.Paint(3);
            @Override public void draw(android.graphics.Canvas canvas){
                int x=getBounds().centerX(),y=getBounds().top+dp(c,14);
                if(space){
                    brush.setColor(ACCENT);canvas.drawRoundRect(x-dp(c,12),getBounds().top-dp(c,6),x+dp(c,12),getBounds().top-dp(c,3),dp(c,2),dp(c,2),brush);
                    brush.setColor(night?0x2459eaff:0x185674ff);
                }else brush.setColor(ACCENT_SOFT);
                canvas.drawRoundRect(x-dp(c,26),y-dp(c,14),x+dp(c,26),y+dp(c,14),dp(c,15),dp(c,15),brush);
            }
            public void setAlpha(int alpha){brush.setAlpha(alpha);}
            public void setColorFilter(android.graphics.ColorFilter f){brush.setColorFilter(f);}
            public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
        });
        s.addState(new int[]{},new ColorDrawable(0));return s;
    }
    private static android.graphics.drawable.Drawable navState(){StateListDrawable s=new StateListDrawable();s.addState(new int[]{android.R.attr.state_focused},shape(ACCENT_DEEP,0));s.addState(new int[]{android.R.attr.state_selected},shape(ACCENT_SOFT,0));s.addState(new int[]{},shape(0x00000000,0));return s;}
    /**
     * 方块图标按钮：返回 / 回首页等二级页面入口统一用它。
     * 电视端没有浏览器地址栏，返回必须是显式可见的实体按钮。
     */
    static Button icon(Context c,String key,String label,Runnable action){Button b=new Button(c);b.setBackground(control(0,ACCENT_SOFT,22));b.setMinWidth(dp(c,48));b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(dp(c,44));b.setPadding(dp(c,12),0,dp(c,12),0);final NavIcon icon=new NavIcon(key,dp(c,22),TEXT);icon.setBounds(0,0,dp(c,22),dp(c,22));b.setCompoundDrawables(icon,null,null,null);b.setGravity(Gravity.CENTER);b.setContentDescription(label);focusable(b,c);b.setOnClickListener(v->action.run());plain(b);b.setOnFocusChangeListener((v,focused)->icon.setColor(focused?ACCENT_DEEP:TEXT));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(c,48),dp(c,48));lp.setMargins(dp(c,3),dp(c,3),dp(c,3),dp(c,3));b.setLayoutParams(lp);return b;}
    /**
     * 图标按钮的底：常态白块，聚焦深青实色块（配白色图标）。
     *
     * 不复用 focus()：那里的淡青块适合压深色文字，而图标按钮里是图标，
     * 淡青底上的青绿图标几乎看不见，必须用深底白图标。
     */
    private static android.graphics.drawable.Drawable iconState(){StateListDrawable s=new StateListDrawable();s.addState(new int[]{android.R.attr.state_focused},shape(ACCENT_DEEP,0));s.addState(new int[]{},shape(CARD,0));return s;}
    /** 元信息标签：类型 / 年份 / 地区 */
    static TextView tag(Context c,String value){TextView t=text(c,value,13);t.setTextColor(MUTED);t.setBackground(shape(CHIP,0));t.setPadding(dp(c,10),dp(c,5),dp(c,10),dp(c,5));t.setSingleLine(true);return t;}
    /** 标签：键 + 值（类型 欧美剧） */
    static TextView tagPair(Context c,String key,String value){TextView t=text(c,"",13);t.setTextColor(MUTED);t.setBackground(shape(CHIP,0));t.setPadding(dp(c,10),dp(c,5),dp(c,10),dp(c,5));t.setSingleLine(true);t.setText(key+" "+value);return t;}
    static Button chipOutline(Context c,String name,boolean active,Runnable action){Button b=button(c,name,action);b.setTextSize(14);b.setSingleLine(true);b.setSelected(active);b.setMinHeight(dp(c,36));LinearLayout.LayoutParams chipLp=new LinearLayout.LayoutParams(-2,dp(c,38));chipLp.rightMargin=dp(c,7);b.setLayoutParams(chipLp);StateListDrawable s=new StateListDrawable();s.addState(new int[]{android.R.attr.state_selected,android.R.attr.state_focused},shape(ACCENT_DEEP,0));s.addState(new int[]{android.R.attr.state_selected},shape(ACCENT_SOFT,0));s.addState(new int[]{android.R.attr.state_focused},shape(ACCENT,0));s.addState(new int[]{},shape(CHIP,0,18));b.setBackground(s);b.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_selected,android.R.attr.state_focused},{android.R.attr.state_selected},{android.R.attr.state_focused},{-android.R.attr.state_selected}},new int[]{ON_ACCENT,ACCENT_DEEP,ON_ACCENT,TEXT}));plain(b);return b;}
    /** 可切换方块：选中为青绿实心（当前剧集），聚焦为深青实色块 */
    static Button chipSolid(Context c,String name,boolean active,Runnable action){Button b=button(c,name,action);b.setTextSize(14);b.setSingleLine(true);b.setSelected(active);b.setMinHeight(dp(c,36));LinearLayout.LayoutParams chipLp=new LinearLayout.LayoutParams(-2,dp(c,38));chipLp.rightMargin=dp(c,7);b.setLayoutParams(chipLp);StateListDrawable s=new StateListDrawable();s.addState(new int[]{android.R.attr.state_selected,android.R.attr.state_focused},shape(ACCENT_DEEP,0));s.addState(new int[]{android.R.attr.state_selected},shape(ACCENT,0));s.addState(new int[]{android.R.attr.state_focused},shape(ACCENT_DEEP,0));s.addState(new int[]{},shape(CHIP,0,18));b.setBackground(s);b.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_selected,android.R.attr.state_focused},{android.R.attr.state_selected},{android.R.attr.state_focused},{-android.R.attr.state_selected}},new int[]{ON_ACCENT,ON_ACCENT,ON_ACCENT,MUTED}));plain(b);return b;}
    static LinearLayout searchField(Context c,String hint,EditText field,Runnable action){
        LinearLayout row=new LinearLayout(c);row.setOrientation(LinearLayout.HORIZONTAL);
        int h=dp(c,tv(c)?52:44),r=h/2;

        // 输入区：直角色块，右边留给搜索按钮
        EditText e=field!=null?field:input(c,hint);
        e.setBackground(null);e.setPadding(dp(c,14),0,dp(c,8),0);e.setSingleLine(true);
        e.setTextSize(15);e.setTextColor(TEXT);e.setHintTextColor(FAINT);
        if(e.getHint()==null||e.getHint().length()==0)e.setHint(hint);

        // 清除按钮：输入有内容时才出现，用 × 划掉当前输入
        //
        // 三个坑：
        //   1) 系统 Button 自带一块深灰圆角底，不清掉的话电视上就是一块灰方块 ——
        //      比图标本身还显眼，看着像禁用按钮。
        //   2) Button 的文本块会预留 compoundDrawablePadding，图标不在正中，
        //      所以改用 ImageButton（ImageView 自己居中），跟搜索按钮一致。
        //   3) × 的颜色要跟着底色走：输入区聚焦时底色是青绿，× 用白；
        //      没聚焦时底色是浅灰，× 用深青。深青压在青绿底上看不清。
        ImageButton clear=new ImageButton(c);
        NavIcon cross=new NavIcon("close",dp(c,20),ACCENT_DEEP);
        clear.setImageDrawable(cross);
        clear.setScaleType(ImageView.ScaleType.CENTER);
        clear.setPadding(0,0,0,0);
        clear.setBackground(null);
        clear.setContentDescription("清除搜索词");
        focusable(clear,c);
        clear.setVisibility(View.GONE);
        // ImageButton 继承的是 ImageView，不是 Button，plain() 用不上，直接关掉抬升动画
        if(Build.VERSION.SDK_INT>=21)clear.setStateListAnimator(null);
        clear.setOnClickListener(v->{e.setText("");});
        // 聚焦时深青实心方块 + 白图标（扁平化后一律直角，圆形只留给本身就是圆的图标）
        clear.setOnFocusChangeListener((v,focused)->paintClear(clear,cross,e));

        // 容器右边不留内边距 —— 输入区必须和青绿按钮严丝合缝；
        // × 与按钮之间的空隙由 × 按钮自身的右内边距提供
        LinearLayout input=new LinearLayout(c);input.setOrientation(LinearLayout.HORIZONTAL);input.setGravity(Gravity.CENTER_VERTICAL);
        input.setPadding(dp(c,6),0,0,0);
        input.setBackground(searchInput(r,false));
        input.addView(e,new LinearLayout.LayoutParams(0,-1,1));
        // × 是一个 40dp 的方块，垂直居中；聚焦时的深青底不会撑成整条高
        LinearLayout.LayoutParams clearLp=new LinearLayout.LayoutParams(dp(c,40),dp(c,40));
        clearLp.setMargins(dp(c,2),0,dp(c,4),0);
        input.addView(clear,clearLp);
        row.addView(input,new LinearLayout.LayoutParams(0,h,1));

        // 搜索按钮：青绿实心 + 白色放大镜，紧贴输入区
        //
        // 用 ImageButton 而不是 Button + compoundDrawables：
        // Android 5.0 的 Button 即使文本为空、drawable 放在 drawableStart，
        // 也会在「文本块」前预留 compoundDrawablePadding，图标整体左移近 30px
        // （实测偏移 -28.5px，明显不在按钮正中）。ImageButton 由 ImageView 自行居中。
        ImageButton go=new ImageButton(c);
        NavIcon glass=new NavIcon("search",dp(c,22),ON_ACCENT);
        go.setImageDrawable(glass);
        go.setScaleType(ImageView.ScaleType.CENTER);
        go.setPadding(0,0,0,0);
        go.setBackground(searchButton(r));go.setContentDescription("搜索");
        focusable(go,c);
        go.setOnClickListener(v->action.run());
        if(Build.VERSION.SDK_INT>=21)go.setStateListAnimator(null);
        // 负边距：按钮往左压 2dp，两块看上去是同一个控件的两半，而不是拼在一起的两个控件
        LinearLayout.LayoutParams goLp=new LinearLayout.LayoutParams(dp(c,tv(c)?64:48),h);
        goLp.setMargins(dp(c,8),0,0,0);
        row.addView(go,goLp);

        // 聚焦输入框时输入区换底色；× 的颜色跟着底色重新算一次
        e.setOnFocusChangeListener((v,focused)->{
            input.setBackground(searchInput(r,focused));
            paintClear(clear,cross,e);
        });
        // 有文字才显示清除按钮；文字变化时同步
        e.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(android.text.Editable s){clear.setVisibility(s.length()==0?View.GONE:View.VISIBLE);}
        });
        clear.setVisibility(e.getText().length()==0?View.GONE:View.VISIBLE);

        e.setOnEditorActionListener((v,id,event)->{if(id==android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH){action.run();return true;}return false;});
        return row;
    }
    /**
     * 清除按钮 × 的底色与图标色。
     *
     * 两块底色决定图标色：
     *   × 自己被选中 → 深青实心方块 + 白色图标（焦点必须一眼可见）
     *   输入区聚焦   → 底色是青绿，× 必须是白的，深青压青绿看不清
     *   其余         → 底色是浅灰，× 用深青
     *
     * 输入框和 × 会互相抢焦点，两个焦点监听都调它，按当前焦点状态重算一遍，
     * 谁最后触发谁说了算 —— 不依赖事件先后顺序。
     */
    private static void paintClear(ImageButton clear,NavIcon cross,EditText e){
        if(clear.isFocused()){clear.setBackground(shape(ACCENT_DEEP,0));cross.setColor(ON_ACCENT);return;}
        clear.setBackground(null);
        cross.setColor(e.isFocused()?ON_ACCENT:ACCENT_DEEP);
    }
    private static android.graphics.drawable.Drawable searchInput(int radius,boolean focused){
        GradientDrawable d=new GradientDrawable();
        d.setCornerRadius(radius);d.setColor(focused?ACCENT_LIGHT:CHIP);
        return d;
    }
    /** 搜索按钮背景：青绿实心；聚焦时加深一档，遥控器下更显眼 */
    private static android.graphics.drawable.Drawable searchButton(int radius){
        StateListDrawable s=new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused},shape(ACCENT_DEEP,0));
        s.addState(new int[]{},shape(ACCENT,0));
        return s;
    }
    /** 统一顶栏：左箭头返回 + 标题（+ 右侧动作） */
    static LinearLayout topBar(Context c,String title,Runnable back,Runnable home){LinearLayout bar=row(c);bar.setPadding(dp(c,10),dp(c,8),dp(c,10),dp(c,8));if(back!=null)bar.addView(icon(c,"back","返回上一页",back));TextView titleView=heading(c,title);titleView.setSingleLine(true);titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);bar.addView(titleView,new LinearLayout.LayoutParams(0,-2,1));if(home!=null)bar.addView(icon(c,"home","回首页",home));return bar;}
    static void inset(android.app.Activity a,View root){GradientDrawable sky=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{ACCENT_SOFT,BG,BG});
        sky.setGradientRadius(dp(a,140));
        final GradientDrawable aurora=space?new GradientDrawable(GradientDrawable.Orientation.TR_BL,new int[]{night?0x9c4736af:0x886e67ff,0x00000000,0x00000000}):null;
        if(aurora!=null){aurora.setGradientType(GradientDrawable.RADIAL_GRADIENT);aurora.setGradientCenter(1f,0f);aurora.setGradientRadius(dp(a,380));}
        root.setBackground(new LayerDrawable(new Drawable[]{new ColorDrawable(BG),new Drawable(){
            public void draw(android.graphics.Canvas canvas){
                sky.setBounds(0,0,getBounds().width(),dp(a,320));sky.setAlpha(night?105:145);sky.draw(canvas);
                if(aurora!=null){aurora.setBounds(0,0,getBounds().width(),dp(a,195));aurora.draw(canvas);}
            }
            public void setAlpha(int alpha){}
            public void setColorFilter(android.graphics.ColorFilter filter){}
            public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
        }}));root.setOnApplyWindowInsetsListener((v,insets)->{safeInsets(v,insets);return insets;});if(tv(a))a.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);else lightBars(a);}
    /** 播放页用深色底：视频观看需要沉浸感，浅色边框非常刺眼 */
    static void insetDark(android.app.Activity a,View root){root.setBackgroundColor(DARK);root.setOnApplyWindowInsetsListener((v,insets)->{safeInsets(v,insets);return insets;});if(tv(a))a.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);}
    /**
     * 系统栏避让的兜底入口。
     *
     * 系统栏数值只影响留白，不影响功能，所以任何异常都不能让它把应用带崩 ——
     * 数值算不出来时保持原样（不设内边距），页面照样能用。
     */
    private static void safeInsets(View v,android.view.WindowInsets insets){try{applyInsets(v,insets);}catch(Throwable ignored){}}
    /**
     * 系统栏避让。
     *
     * Android 15（API 35）对 targetSdk 35 的应用强制全面屏：窗口不再被系统栏内缩，
     * 内容会一直画到屏幕边缘，必须自己把系统栏的高度让出来。
     *
     * 只有 Android 15 需要改口径。API 21~34 上窗口仍由系统内缩，
     * 内容拿到的旧接口数值就是当前已生效的内边距，再加一次会变成双重内边距。
     * API 35 起旧接口在全面屏下取不到真实的状态栏/导航栏高度，
     * 必须换成 getInsets(Type.systemBars())，否则底部导航会被压在系统手势条下面、点不到。
     */
    private static void applyInsets(View v,android.view.WindowInsets insets){
        int left,top,right,bottom;
        if(Build.VERSION.SDK_INT>=35){
            android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout());
            left=bars.left;top=bars.top;right=bars.right;bottom=bars.bottom;
            // 键盘弹出时也要让开：全面屏下窗口不再为键盘缩高，
            // 不主动避让的话软键盘会正好盖住底部的导航栏，导航按钮又点不到了。
            //
            // 但 IME 的 inset 只能在键盘可见时取 —— 官方约定 getInsets(Type.ime())
            // 在键盘不可见时会抛 IllegalArgumentException（键盘高度取决于当前
            // EditorInfo 与输入法状态，不可见时拿不到）。
            // onApplyWindowInsets 的第一次回调恰好就发生在键盘还没弹出的时刻，
            // 所以这里必须先用 isVisible(Type.ime()) 判断，否则应用一打开就崩。
            if(insets.isVisible(android.view.WindowInsets.Type.ime()))bottom=Math.max(bottom,insets.getInsets(android.view.WindowInsets.Type.ime()).bottom);
        }else{
            left=insets.getSystemWindowInsetLeft();top=insets.getSystemWindowInsetTop();
            right=insets.getSystemWindowInsetRight();bottom=insets.getSystemWindowInsetBottom();
        }
        v.setPadding(left,top,right,bottom);
    }
    /**
     * 浅色系统栏图标。
     *
     * 只在 Android 15 起生效：targetSdk 35 的应用在 Android 15 上系统栏强制透明，
     * 底下就是我们的暖白底 —— 默认的白色图标压在暖白底上几乎看不见，必须换成深色。
     * Android 11~14 的系统栏仍是主题里的深色底（#0B101A），白色图标本来就对，
     * 那几版维持原样，不做改动。
     *
     * 整段包 try/catch：系统栏外观只是「好不好看」，算不出来就保持系统默认，
     * 绝不能因为它把应用带崩 —— 这条路径只在 API 35 上执行，出错就是白屏闪退。
     */
    private static void lightBars(android.app.Activity a){
        if(Build.VERSION.SDK_INT<35){
            a.getWindow().setStatusBarColor(Build.VERSION.SDK_INT<23?DARK:BG);
            a.getWindow().setNavigationBarColor(Build.VERSION.SDK_INT<26?DARK:BG);
            View decor=a.getWindow().getDecorView();
            int bits=(Build.VERSION.SDK_INT>=23?8192:0)|(Build.VERSION.SDK_INT>=26?16:0);
            int current=decor.getSystemUiVisibility();
            decor.setSystemUiVisibility(night?current&~bits:current|bits);return;
        }
        try{
            android.view.WindowInsetsController controller=a.getWindow().getInsetsController();
            if(controller==null)return;
            int mask=android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
            if(Build.VERSION.SDK_INT>=26)mask|=android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            controller.setSystemBarsAppearance(night?0:mask,mask);
        }catch(Throwable ignored){}
    }
    // Reserve the end of a long name for a season number or subtitle.
    static void filmTitle(TextView label,String title){
        label.setText(title);label.setContentDescription(title);
        label.setTag(title);
        label.post(()->{
            if(!title.equals(label.getTag()))return;
            int w=label.getWidth()-label.getPaddingLeft()-label.getPaddingRight();
            if(w<=0||label.getPaint().measureText(title)<=w*1.85f)return;
            int end=label.getPaint().breakText(title,false,w*.96f-label.getPaint().measureText("…"),null);
            int start=label.getPaint().breakText(title,true,w*.9f,null);
            if(end<1||start<1||start+end>=title.length())return;
            String tail=title.substring(title.length()-end);
            java.util.regex.Matcher part=java.util.regex.Pattern.compile("第[一二三四五六七八九十百零〇两0-9]+[季部篇辑]|(?i:S[0-9]{1,3})(?![0-9])").matcher(title);
            if(part.find()&&!tail.contains(part.group())&&part.end()>start)tail=part.group();
            label.setText(title.substring(0,start)+"\n…"+tail);
        });
    }
    static ImageView selectionMark(Context c,boolean checked){
        ImageView mark=new ImageView(c);
        mark.setBackground(circle(checked?ACCENT:CARD));
        mark.setImageDrawable(new NavIcon(checked?"tick":"unchecked",dp(c,24),checked?ON_ACCENT:FAINT));
        mark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return mark;
    }
    static View poster(Context c,Catalog.Item item,int width,Runnable click){
        LinearLayout card=column(c);card.setBackground(tv(c)?focus():linkState());card.setPadding(0,0,0,dp(c,5));focusable(card,c);card.setClickable(true);card.setContentDescription(item.title);card.setOnClickListener(v->click.run());
        FrameLayout art=new RoundedFrame(c,13);art.setBackground(shape(CHIP,0,13));TextView placeholder=label(c,"影小星",12,(FAINT&0xffffff)|0x66000000);placeholder.setGravity(Gravity.CENTER);art.addView(placeholder,new FrameLayout.LayoutParams(-1,-1));ImageView image=new ImageView(c);image.setScaleType(ImageView.ScaleType.CENTER_CROP);art.addView(image,new FrameLayout.LayoutParams(-1,-1));
        TextView rating=label(c,item.rating.isEmpty()?item.year:"★ "+item.rating,11,0xffffdf94);rating.setTypeface(null,Typeface.BOLD);rating.setBackground(shape(0xd3151a24,0,8));rating.setPadding(dp(c,6),dp(c,2),dp(c,6),dp(c,2));FrameLayout.LayoutParams badge=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.END);badge.setMargins(0,0,dp(c,6),dp(c,6));art.addView(rating,badge);if(rating.getText().length()==0)rating.setVisibility(View.GONE);
        if(!item.poster.isEmpty())Images.load(c,item.poster,image);
        card.addView(art,new LinearLayout.LayoutParams(-1,dp(c,width*7/5)));TextView title=label(c,item.title,tv(c)?16:14,TEXT);title.setTypeface(null,Typeface.BOLD);title.setLines(2);filmTitle(title,item.title);title.setEllipsize(android.text.TextUtils.TruncateAt.END);title.setPadding(dp(c,2),dp(c,8),0,0);card.addView(title);
        String subtitle=!item.remarks.isEmpty()?item.remarks:(!item.category.isEmpty()?item.category:item.sourceName);TextView sub=label(c,subtitle,12,MUTED);sub.setTextColor(cardText());sub.setMaxLines(1);sub.setEllipsize(android.text.TextUtils.TruncateAt.END);sub.setPadding(dp(c,1),dp(c,2),0,0);card.addView(sub);
        // 卡片被选中（网格里的选中项）或拿到焦点时，整张卡片会换成实心淡青底 ——
        // 常态的灰字压在淡青底上偏糊，遥控器移动选中项时看不清自己停在哪一张。
        // 所以副标题的颜色交给 ColorStateList 按选中/聚焦状态自己切换，不再在这里手动改。
        card.setOnFocusChangeListener((v,focused)->{if(tv(c))scale(v,focused?1.035f:1f);});return card;
    }
    /**
     * 卡片文字色：常态灰字，选中或聚焦时深色字。
     *
     * 选中态用淡青底（ACCENT_LIGHT），深色字压在上面才看得清；
     * 灰字（110,116,128）压在淡青底上对比度不够，遥控器扫过去像没变化。
     */
    static android.content.res.ColorStateList cardText(){
        return new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_selected},{android.R.attr.state_focused},{-android.R.attr.state_selected,-android.R.attr.state_focused}},
                new int[]{TEXT,TEXT,MUTED});
    }
    /**
     * 聚焦时的轻微放大。
     *
     * 不用 View.animate()：它在 Android 5.0 上用 WeakReference 持有目标视图，
     * 视图一旦被回收或移出窗口，PropertyValuesHolder 就会拿到 null 目标，
     * 在 nCallFloatMethod 里触发 JNI 检查失败并 abort 整个进程（电视上直接闪退）。
     * 改为自己管理缩放值与动画，只在视图仍挂在窗口上时才启动。
     */
    private static void scale(View v,float value){
        v.setScaleX(value);v.setScaleY(value);
        android.animation.ValueAnimator animator=android.animation.ValueAnimator.ofFloat(v.getScaleX(),value);
        animator.setDuration(120);animator.addUpdateListener(a->{Object value2=a.getAnimatedValue();if(value2==null)return;float f=(Float)value2;if(v.isShown()||f==value)v.setScaleX(f);v.setScaleY(f);});
        animator.start();
    }
    /**
     * 淡入淡出。
     *
     * 同样避开 View.animate()：Android 5.0 的 ViewPropertyAnimator 用 WeakReference
     * 持有目标，视图被移除后动画目标会变成 null 并在 JNI 层 abort 进程。
     * 这里自己驱动 alpha 值，结束后再执行收尾动作。
     *
     * 可见性判断用 isShown()：它在视图挂到已显示的窗口上时才为 true。
     * 不能用 getWindowVisibility() —— 刚 setVisibility(VISIBLE) 的那一帧，
     * 窗口还没完成绘制，它返回 GONE，于是 alpha 永远停在 0，
     * 界面看着是「面板没弹出来」，而调用方的状态位却已经是「已显示」，
     * 后续按键全部被状态判断挡掉，播放器就再也唤不出控制条了。
     */
    static void fade(View v,float to,int duration,Runnable end){
        android.animation.ValueAnimator animator=android.animation.ValueAnimator.ofFloat(v.getAlpha(),to);
        animator.setDuration(duration);animator.addUpdateListener(a->{Object value=a.getAnimatedValue();if(value==null)return;float f=(Float)value;if(v.isShown()||f==to)v.setAlpha(f);});
        animator.addListener(new android.animation.AnimatorListenerAdapter(){
            @Override public void onAnimationEnd(android.animation.Animator animation){if(end!=null)end.run();}
        });
        animator.start();
    }
    /**
     * 复用已有卡片：只更新内容，不重建视图层级。
     *
     * 网格滚动时 Adapter 复用被回收的卡片，若每次都新建 View，
     * 会持续创建 View 并触发图片加载，滚动明显发涩。
     * 卡片层级固定为 [封面容器, 标题, 副标题]，封面容器内固定为 [占位, 图片, 角标]。
     */
    static void rebindPoster(Context c,View card,Catalog.Item item,Runnable click){
        if(!(card instanceof LinearLayout))return;
        LinearLayout root=(LinearLayout)card;
        if(root.getChildCount()<3||!(root.getChildAt(0) instanceof FrameLayout))return;
        FrameLayout art=(FrameLayout)root.getChildAt(0);
        if(art.getChildCount()<3)return;
        ImageView image=(ImageView)art.getChildAt(1);
        TextView rating=(TextView)art.getChildAt(2);
        TextView title=(TextView)root.getChildAt(1);
        TextView sub=(TextView)root.getChildAt(2);
        card.setContentDescription(item.title);
        card.setOnClickListener(v->click.run());
        String badge=item.rating.isEmpty()?item.year:"★ "+item.rating;
        rating.setText(badge);rating.setVisibility(badge.length()==0?View.GONE:View.VISIBLE);
        filmTitle(title,item.title);
        String subtitle=!item.remarks.isEmpty()?item.remarks:(!item.category.isEmpty()?item.category:item.sourceName);
        sub.setText(subtitle);
        if(!item.poster.isEmpty())Images.load(c,item.poster,image);
        else{image.setTag(null);image.setImageDrawable(null);}
    }
    /** 按文案把胶囊行里对应的一项标成选中态（单选组用） */
    static void markChip(LinearLayout row,String text){for(int n=0;n<row.getChildCount();n++)if(row.getChildAt(n) instanceof Button){Button b=(Button)row.getChildAt(n);b.setSelected(text.equals(b.getText().toString()));}}
    /** 单行输入框：纯白色块，替代系统下划线样式 */
    static EditText input(Context c,String hint){EditText e=new EditText(c);e.setSingleLine(true);e.setTextSize(16);e.setTextColor(TEXT);e.setHintTextColor(FAINT);e.setHint(hint);e.setBackground(control(CHIP,ACCENT_SOFT,14));e.setMinHeight(dp(c,48));e.setPadding(dp(c,14),0,dp(c,14),0);return e;}
    static void message(Context c,String text){UiDialog.message((Activity)c,"提示",text);}
    static void toast(Context c,String text){Toast.makeText(c,text,Toast.LENGTH_SHORT).show();}
}
