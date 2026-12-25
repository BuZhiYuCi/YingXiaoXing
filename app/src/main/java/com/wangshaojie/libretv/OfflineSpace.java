package com.wangshaojie.libretv;

import android.app.Activity;
import android.view.*;
import android.widget.*;
import androidx.media3.exoplayer.offline.Download;
import java.util.List;

/** Device free space already excludes all downloaded bytes. */
@androidx.media3.common.util.UnstableApi
final class OfflineSpace {
    private final Activity a;
    private final List<Download> jobs;
    final LinearLayout card;
    private final TextView used,free;
    private int dp(int value){return Ui.dp(a,value);}
    private String size(long n){return android.text.format.Formatter.formatFileSize(a,n);}
    OfflineSpace(Activity activity,List<Download> all){
        a=activity;jobs=all;
        card=Ui.row(a);card.setPadding(dp(16),dp(10),dp(12),dp(10));
        card.setBackground(Ui.control(Ui.ACCENT_SOFT,Ui.ACCENT_LIGHT,18));
        Ui.focusable(card,a);card.setOnClickListener(v->details());
        used=metric("离线占用");
        View line=new View(a);line.setBackgroundColor(Ui.ACCENT_LIGHT);
        card.addView(line,new LinearLayout.LayoutParams(dp(1),dp(32)));
        free=metric("设备可用");
        ImageView next=new ImageView(a);next.setImageDrawable(new NavIcon("chevron",dp(17),Ui.ACCENT_DEEP));
        card.addView(next,dp(18),dp(18));
    }
    private TextView metric(String title){
        LinearLayout col=Ui.column(a);
        if(card.getChildCount()>0)col.setPadding(dp(14),0,0,0);
        col.addView(Ui.label(a,title,12,Ui.ACCENT_DEEP));
        TextView value=Ui.heading(a,"—");value.setTextSize(18);
        col.addView(value);card.addView(col,new LinearLayout.LayoutParams(0,-2,1));
        return value;
    }
    // Use the same conservative figure as download preflight; do not count reclaimable data.
    private long availableNow(){return a.getFilesDir().getUsableSpace();}
    void update(){
        used.setText(size(Offline.used(a)));free.setText(size(availableNow()));
        card.setContentDescription("离线占用 "+used.getText()+"，设备可用 "+free.getText()+"，查看空间详情");
    }
    private void row(LinearLayout body,String title,String value){
        LinearLayout line=Ui.row(a);line.setPadding(0,dp(7),0,dp(7));
        line.addView(Ui.label(a,title,14,Ui.MUTED),new LinearLayout.LayoutParams(0,-2,1));
        TextView data=Ui.label(a,value,14,Ui.TEXT);data.setGravity(Gravity.END);
        line.addView(data,new LinearLayout.LayoutParams(0,-2,1));body.addView(line);
    }
    static long margin(long available,long remaining){
        return available-DownloadPlan.add(remaining,DownloadPlan.RESERVE);
    }
    static String verdict(long left,int unknown){
        if(left<0)return unknown>0?"空间至少还差":"预计还差";
        return unknown>0?"部分任务大小未知":"扣除队列和预留后约剩";
    }
    private void details(){
        long available=availableNow();
        DownloadPlan.Budget queue=DownloadPlan.queued(jobs);
        long left=margin(available,queue.bytes);
        LinearLayout body=Ui.column(a);
        String label=verdict(left,queue.unknown);
        if(left<0||queue.unknown==0)label+="  "+size(Math.abs(left));
        TextView note=Ui.label(a,label,16,left<0?Ui.BAD:Ui.ACCENT_DEEP);
        note.setBackground(Ui.shape(Ui.ACCENT_SOFT,0,14));Ui.padding(note,14);body.addView(note);
        body.addView(Ui.gap(a,8));
        row(body,"离线视频占用",size(Offline.used(a)));
        row(body,"设备可用空间",size(available));
        row(body,"队列还需下载",queue.unknown>0&&queue.bytes==0?"未知":(queue.bytes>0?"约 ":"")+size(queue.bytes));
        if(queue.unknown>0)row(body,"未计入的任务",queue.unknown+" 项大小未知");
        row(body,"安全预留","128 MiB");
        body.addView(Ui.gap(a,10));
        TextView help=Ui.label(a,"按打开时的队列估算，包含等待 Wi-Fi 的任务，不含手动暂停或失败的任务。已下载的部分不会重复扣除。",13,Ui.MUTED);
        help.setLineSpacing(dp(3),1);body.addView(help);
        UiDialog.custom(a,"离线空间详情",body,null,null);
    }
}
