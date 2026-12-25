package com.wangshaojie.libretv;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import static com.wangshaojie.libretv.Ui.dp;

/** Shared window frame. Only the content scrolls, never the action bar. */
final class UiDialog {
    interface OnPick { void pick(int index); }
    interface OnConfirm { boolean run(); }
    interface OnMany { void accept(boolean[] choices); }

    private static final class Panel extends LinearLayout {
        Panel(Activity a){super(a);setOrientation(VERTICAL);}
        @Override protected void onMeasure(int w,int h){
            int cap=(int)(getResources().getDisplayMetrics().heightPixels*.88f);
            if(MeasureSpec.getMode(h)!=MeasureSpec.UNSPECIFIED)cap=Math.min(cap,MeasureSpec.getSize(h));
            super.onMeasure(w,MeasureSpec.makeMeasureSpec(cap,MeasureSpec.AT_MOST));
        }
    }

    private static final class Sheet {
        final Activity a;
        final Dialog dialog;
        final Panel panel;
        final LinearLayout header,actions;
        final boolean bottom;
        final int pad;
        Button safe;
        Sheet(Activity a,String title,boolean picker){
            this.a=a;
            android.content.res.Configuration cfg=a.getResources().getConfiguration();
            bottom=picker&&!Ui.tv(a)&&cfg.screenWidthDp<600&&cfg.screenHeightDp>cfg.screenWidthDp;
            pad=dp(a,cfg.screenWidthDp<360?16:20);
            dialog=new Dialog(a);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            panel=new Panel(a);panel.setBackground(Ui.shape(Ui.SURFACE,0,26));
            panel.setPadding(pad,dp(a,14),pad,dp(a,18));
            header=Ui.row(a);
            TextView heading=Ui.heading(a,title);heading.setTextSize(Ui.tv(a)?22:19);
            heading.setMaxLines(2);heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
            header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
            header.setMinimumHeight(dp(a,40));panel.addView(header);
            panel.addView(Ui.gap(a,10));
            actions=Ui.row(a);
        }
        void closeIcon(){
            Button close=Ui.icon(a,"close","关闭",dialog::dismiss);
            close.setBackground(Ui.control(Ui.CHIP,Ui.ACCENT_SOFT,20));
            close.setPadding(dp(a,8),dp(a,8),dp(a,8),dp(a,8));
            header.addView(close,new LinearLayout.LayoutParams(dp(a,38),dp(a,38)));
            safe=close;
        }
        void content(View content){
            View viewport=content;
            if(!(content instanceof ScrollView)&&!(content instanceof AbsListView)){
                ScrollView scroll=new ScrollView(a);scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
                scroll.addView(content,new ScrollView.LayoutParams(-1,-2));viewport=scroll;
            }
            panel.addView(viewport,new LinearLayout.LayoutParams(-1,-2,1));
        }
        Button action(String label,boolean primary,boolean danger,Runnable run){
            Button b=Ui.button(a,label,run);b.setTextSize(15);b.setTypeface(null,Typeface.BOLD);
            b.setMinimumHeight(dp(a,48));b.setPadding(dp(a,5),dp(a,6),dp(a,5),dp(a,6));
            int fill=danger?(Ui.night?0xffffa0ab:0xffc5394e):primary?Ui.ACCENT:Ui.CHIP;
            b.setBackground(Ui.space&&primary&&!danger?Ui.launchButton(16):Ui.control(fill,danger?0xffa92840:primary?Ui.ACCENT_DEEP:Ui.ACCENT_SOFT,16));
            b.setTextColor(danger?(Ui.night?0xff46131b:Color.WHITE):primary?Ui.ON_ACCENT:Ui.TEXT);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
            if(actions.getChildCount()>0)lp.leftMargin=dp(a,10);
            actions.addView(b,lp);if(safe==null)safe=b;
            return b;
        }
        Dialog show(){
            if(actions.getChildCount()>0){panel.addView(Ui.gap(a,18));panel.addView(actions);}
            dialog.setContentView(panel);
            Window w=dialog.getWindow();
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(Ui.night?.62f:.38f);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            dialog.setCanceledOnTouchOutside(true);
            dialog.setOnShowListener(x->{
                int width=Math.min(a.getResources().getDisplayMetrics().widthPixels-dp(a,bottom?20:36),dp(a,Ui.tv(a)?620:480));
                w.setLayout(width,ViewGroup.LayoutParams.WRAP_CONTENT);
                w.setGravity(bottom?Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL:Gravity.CENTER);
                if(bottom){WindowManager.LayoutParams lp=w.getAttributes();lp.y=dp(a,12);w.setAttributes(lp);}
                if(safe!=null)safe.requestFocus();
            });
            dialog.show();return dialog;
        }
    }
    private static TextView description(Activity a,String text){
        TextView copy=Ui.label(a,text,15,Ui.MUTED);copy.setLineSpacing(dp(a,4),1);return copy;
    }
    static Dialog confirm(Activity a,String title,String message,String cancel,String ok,Runnable run){
        return confirm(a,title,message,cancel,ok,run,false);
    }
    static Dialog confirm(Activity a,String title,String message,String cancel,String ok,Runnable run,boolean focusConfirm){
        Sheet s=new Sheet(a,title,false);s.content(description(a,message));
        s.action(cancel,false,false,s.dialog::dismiss);
        boolean danger=ok.contains("删除")||ok.contains("清空")||ok.contains("覆盖");
        Button yes=s.action(ok,true,danger,()->{s.dialog.dismiss();if(run!=null)run.run();});
        if(focusConfirm&&!danger)s.safe=yes;
        return s.show();
    }
    static Dialog measuredRoutes(Activity a,String text,Runnable original,Runnable recommended){
        Sheet s=new Sheet(a,"测速结果",true);s.content(description(a,text));
        s.action("取消",false,false,s.dialog::dismiss);
        s.action("用原线路",false,false,()->{s.dialog.dismiss();original.run();});
        s.action("采用优选",true,false,()->{s.dialog.dismiss();recommended.run();});
        return s.show();
    }
    static Dialog message(Activity a,String title,String text){
        Sheet s=new Sheet(a,title,false);s.content(description(a,text));
        s.action("知道了",true,false,s.dialog::dismiss);return s.show();
    }
    static Dialog form(Activity a,String title,View content,String cancel,String ok,OnConfirm confirm){
        Sheet s=new Sheet(a,title,true);s.content(content);
        s.action(cancel,false,false,s.dialog::dismiss);
        s.action(ok,true,false,()->{if(confirm==null||confirm.run())s.dialog.dismiss();});
        return s.show();
    }
    static Dialog custom(Activity a,String title,View content,String neutral,Runnable run){
        Sheet s=new Sheet(a,title,true);s.content(content);
        if(neutral!=null)s.action(neutral,false,false,()->{s.dialog.dismiss();if(run!=null)run.run();});
        s.safe=s.action("关闭",true,false,s.dialog::dismiss);return s.show();
    }
    static Dialog list(Activity a,String title,String[] items,int checked,OnPick pick){
        Sheet s=new Sheet(a,title,true);s.closeIcon();
        LinearLayout column=Ui.column(a);
        for(int k=0;k<items.length;k++){
            final int at=k;
            boolean chosen=checked==k;
            LinearLayout row=Ui.row(a);Ui.focusable(row,a);
            row.setMinimumHeight(dp(a,52));
            row.setPadding(dp(a,14),dp(a,10),dp(a,14),dp(a,10));
            row.setBackground(Ui.control(chosen?Ui.ACCENT_SOFT:Ui.SURFACE,Ui.CHIP,15));
            TextView label=Ui.label(a,items[k],16,chosen?Ui.ACCENT_DEEP:items[k].startsWith("删除")?Ui.BAD:Ui.TEXT);
            label.setMaxLines(3);label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            if(chosen)label.setTypeface(null,Typeface.BOLD);
            row.addView(label,new LinearLayout.LayoutParams(0,-2,1));
            if(chosen||checked<0){
                ImageView mark=new ImageView(a);
                mark.setImageDrawable(new NavIcon(chosen?"tick":"chevron",dp(a,20),chosen?Ui.ACCENT_DEEP:Ui.FAINT));
                row.addView(mark);
            }
            row.setSelected(chosen);
            row.setOnClickListener(v->{s.dialog.dismiss();if(pick!=null)pick.pick(at);});
            column.addView(row);
            if(chosen&&items.length>5)row.post(()->row.requestRectangleOnScreen(new android.graphics.Rect(0,0,row.getWidth(),row.getHeight()),true));
        }
        s.content(column);return s.show();
    }
    static Dialog episodes(Activity a,String[] names,OnMany confirm){
        Sheet s=new Sheet(a,"缓存选集",true);
        boolean[] selected=new boolean[names.length];selected[0]=names.length==1;
        Button all=Ui.link(a,"全选",()->{});s.header.addView(all);
        int split=names[0].lastIndexOf(" · ");
        String prefix=split>0?names[0].substring(0,split+3):"";
        for(String label:names)if(!label.startsWith(prefix)||label.length()<=prefix.length()){prefix="";break;}
        final String[] labels=new String[names.length];
        boolean compact=true;
        for(int k=0;k<names.length;k++){
            labels[k]=names[k].substring(prefix.length());
            if(labels[k].length()>5)compact=false;
        }
        final boolean grid=compact&&labels.length>1&&a.getResources().getConfiguration().fontScale<=1.2f;
        String hint=prefix.isEmpty()?"仅下载已获授权的内容":prefix+"共 "+names.length+" 集";
        TextView note=Ui.label(a,hint,14,Ui.MUTED);note.setMaxLines(2);note.setEllipsize(android.text.TextUtils.TruncateAt.END);
        s.panel.addView(note);s.panel.addView(Ui.gap(a,14));
        GridView list=new GridView(a);
        int width=a.getResources().getConfiguration().screenWidthDp;
        int columns=grid?(width>=470?4:width>=370?3:2):1;
        list.setNumColumns(columns);list.setHorizontalSpacing(dp(a,8));list.setVerticalSpacing(dp(a,8));
        list.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);list.setSelector(new ColorDrawable(0));
        BaseAdapter adapter=new BaseAdapter(){
            public int getCount(){return names.length;}
            public String getItem(int k){return names[k];}
            public long getItemId(int k){return k;}
            public View getView(int k,View reuse,ViewGroup parent){
                TextView text=reuse instanceof TextView?(TextView)reuse:Ui.label(a,"",15,Ui.TEXT);
                boolean on=selected[k];
                text.setText(labels[k]);text.setTextSize(grid?14:15);
                text.setGravity(grid?Gravity.CENTER:Gravity.CENTER_VERTICAL);
                text.setTextColor(on?Ui.ACCENT_DEEP:Ui.TEXT);
                text.setTypeface(null,on?Typeface.BOLD:Typeface.NORMAL);
                int side=dp(a,grid?6:14);
                text.setPadding(side,dp(a,10),side,dp(a,10));text.setMinHeight(dp(a,48));
                StateListDrawable states=new StateListDrawable();
                states.addState(new int[]{android.R.attr.state_selected},Ui.shape(Ui.ACCENT_SOFT,Ui.ACCENT_DEEP,14));
                states.addState(new int[]{android.R.attr.state_pressed},Ui.shape(Ui.ACCENT_SOFT,0,14));
                states.addState(new int[]{},Ui.shape(on?Ui.ACCENT_SOFT:Ui.CHIP,on?Ui.ACCENT:0,14));
                text.setBackground(states);
                text.setCompoundDrawablePadding(dp(a,grid?1:12));
                text.setCompoundDrawablesWithIntrinsicBounds(null,null,grid&&!on?null:new NavIcon(
                    grid?"tick":on?"checked":"unchecked",dp(a,grid?15:22),on?Ui.ACCENT_DEEP:Ui.FAINT),null);
                text.setActivated(on);text.setContentDescription(names[k]+(on?"，已选":"，未选"));
                return text;
            }
        };
        list.setAdapter(adapter);s.content(list);
        if(!prefix.isEmpty()&&a.getResources().getConfiguration().screenHeightDp>=440){
            TextView tip=Ui.label(a,"仅下载已获授权的内容",12,Ui.MUTED);
            tip.setPadding(0,dp(a,10),0,0);s.panel.addView(tip);
        }
        s.action("取消",false,false,s.dialog::dismiss);
        Button ok=s.action("下载",true,false,()->{s.dialog.dismiss();confirm.accept(selected);});
        Runnable update=()->{
            int n=0;for(boolean b:selected)if(b)n++;
            all.setText(n==names.length?"取消全选":"全选");ok.setText("下载 ("+n+")");
            ok.setEnabled(n>0);ok.setAlpha(n>0?1f:.45f);adapter.notifyDataSetChanged();
        };
        list.setOnItemClickListener((p,v,k,id)->{selected[k]=!selected[k];update.run();});
        all.setOnClickListener(v->{
            boolean any=false;for(boolean b:selected)if(!b)any=true;
            Arrays.fill(selected,any);update.run();
        });
        update.run();return s.show();
    }
}
