package com.wangshaojie.libretv;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;
import static com.wangshaojie.libretv.Ui.*;

/** 手机和平板精选区。片名、评分和入口总是与当前封面绑定。 */
final class Spotlight extends Ui.RoundedFrame {
    interface Select { void open(Catalog.Item item); }
    private final Select pick;
    private final ImageView cover;
    private final TextView name,info,flag,cta;
    private final LinearLayout dots;
    private final Runnable fallback;
    private List<Catalog.Item> cards=Collections.emptyList();
    private int index;
    private float startX,startY;
    private boolean swiping;
    private final Runnable tick=new Runnable(){
        public void run(){
            if(isShown()&&hasWindowFocus()&&getGlobalVisibleRect(new Rect()))step(1);
            schedule();
        }
    };
    private void schedule(){
        removeCallbacks(tick);
        if(cards.size()>1&&isAttachedToWindow()&&hasWindowFocus()&&isShown()
                &&!((android.view.accessibility.AccessibilityManager)getContext().getSystemService(Context.ACCESSIBILITY_SERVICE)).isTouchExplorationEnabled())
            postDelayed(tick,6500);
    }
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(focus)schedule();else removeCallbacks(tick);}
    @Override protected void onDetachedFromWindow(){removeCallbacks(tick);super.onDetachedFromWindow();}
    private int d(int v){return dp(getContext(),v);}
    public Spotlight(Context c){this(c,false,item->{},()->{});}
    @Override public boolean performClick(){return super.performClick();}
    Spotlight(Context c,boolean wide,Select pick,Runnable fallback){
        super(c,18);this.pick=pick;this.fallback=fallback;
        
        setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff24214f,0xff5754d2,0xff202342}));
        cover=new ImageView(c){
            @Override public void setImageBitmap(Bitmap bm){super.setImageBitmap(bm);crop();}
        };cover.setScaleType(ImageView.ScaleType.MATRIX);
        cover.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->crop());
        addView(cover,new LayoutParams(-1,-1));
        View shade=new View(c);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,new int[]{0xe10a0d18,0x6509101a,0x00000000,0x20000000}));
        addView(shade,new LayoutParams(-1,-1));
        View left=new View(c);
        left.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{wide?0xab0b1420:0x44061420,0}));
        addView(left);
        int pad=wide?28:16;
        flag=label(c,"今日精选",12,Color.WHITE);
        flag.setPadding(d(10),d(5),d(10),d(5));flag.setBackground(shape(0x7809101c,0x30ffffff,18));
        LayoutParams badge=new LayoutParams(-2,-2,Gravity.TOP|Gravity.START);badge.setMargins(d(pad),d(pad),0,0);addView(flag,badge);
        LinearLayout text=column(c);
        name=label(c,"发现好片",wide?32:24,Color.WHITE);name.setTypeface(null,Typeface.BOLD);
        name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);name.setShadowLayer(5,0,1,0x80000000);
        info=label(c,"浏览热门电影",wide?16:13,0xffe1e9f3);info.setSingleLine(true);
        text.addView(name);text.addView(gap(c,4));text.addView(info);
        LayoutParams copy=new LayoutParams(-1,-2,Gravity.BOTTOM);copy.setMargins(d(pad),0,d(wide?165:108),d(pad+16));addView(text,copy);
        cta=label(c,"去发现",wide?16:14,0xff131939);
        cta.setGravity(Gravity.CENTER);cta.setTypeface(null,Typeface.BOLD);
        GradientDrawable lime=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xff93e7ff,0xffc6caff});
        lime.setCornerRadius(d(24));cta.setBackground(lime);
        LayoutParams action=new LayoutParams(d(wide?112:82),d(wide?44:36),Gravity.END|Gravity.BOTTOM);
        action.setMargins(0,0,d(pad),d(pad+17));addView(cta,action);
        dots=row(c);
        LayoutParams dotsLp=new LayoutParams(-2,d(6),Gravity.START|Gravity.BOTTOM);dotsLp.setMargins(d(pad),0,0,d(pad-2));addView(dots,dotsLp);
        setOnClickListener(v->{if(cards.isEmpty())fallback.run();else pick.open(cards.get(index));});
    }
    private void crop(){
        if(cover.getDrawable()==null||cover.getWidth()==0)return;
        float w=cover.getDrawable().getIntrinsicWidth(),h=cover.getDrawable().getIntrinsicHeight();
        if(w<=0||h<=0)return;
        float scale=Math.max(cover.getWidth()/w,cover.getHeight()/h);
        Matrix m=new Matrix();m.setScale(scale,scale);
        m.postTranslate((cover.getWidth()-w*scale)*.5f,(cover.getHeight()-h*scale)*.30f);
        cover.setImageMatrix(m);
    }
    void bind(List<Catalog.Item> items){
        if(items.isEmpty())return;
        cards=new ArrayList<>(items.subList(0,Math.min(items.size(),5)));
        index=Math.min(index,cards.size()-1);step(0);schedule();
    }
    private void step(int by){
        if(cards.isEmpty())return;
        index=(index+by+cards.size())%cards.size();
        Catalog.Item film=cards.get(index);
        name.setText(film.title);
        flag.setText(film.source.isEmpty()?"今日精选":"最近更新");
        info.setText((film.rating.isEmpty()?"":"★ "+film.rating+"    ·    ")+(film.category.isEmpty()?"电影":film.category)
                +(film.year.isEmpty()?"":"   "+film.year));
        cta.setText(film.source.isEmpty()?"找片源":"看详情");
        setContentDescription(film.title+"，"+cta.getText()+"，"+(index+1)+"/"+cards.size());
        Images.load(getContext(),film.poster,cover);crop();
        dots.removeAllViews();
        for(int i=0;i<cards.size()&&cards.size()>1;i++){
            View dot=new View(getContext());dot.setBackground(shape(i==index?0xff99ddff:0x80ffffff,0,4));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(d(i==index?16:5),d(4));lp.rightMargin=d(4);dots.addView(dot,lp);
        }
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        float dx=e.getX()-startX,dy=e.getY()-startY;
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                startX=e.getX();startY=e.getY();swiping=false;removeCallbacks(tick);return true;
            case MotionEvent.ACTION_MOVE:
                if(Math.abs(dx)>d(10)&&Math.abs(dx)>Math.abs(dy)*1.3){
                    swiping=true;getParent().requestDisallowInterceptTouchEvent(true);
                }return true;
            case MotionEvent.ACTION_UP:
                if(swiping){if(Math.abs(dx)>d(28))step(dx<0?1:-1);}
                else if(Math.abs(dx)<d(12)&&Math.abs(dy)<d(12))performClick();
                schedule();return true;
            case MotionEvent.ACTION_CANCEL:schedule();return true;
            default:return true;
        }
    }
}
