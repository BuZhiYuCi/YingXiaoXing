package com.wangshaojie.libretv;

import android.app.Activity;
import android.os.Bundle;
import android.widget.*;
import java.util.concurrent.*;
import java.util.Locale;

/** Only report the four buckets Store.clearAppCache actually removes. */
public final class CacheActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Store store;
    private TextView total,notice;
    private Button clear;
    private final TextView[] values=new TextView[4];
    @Override public void onCreate(Bundle state){
        super.onCreate(state);store=new Store(this);Ui.palette(this,store.object("preferences"));
        LinearLayout root=Ui.column(this);Ui.inset(this,root);
        root.addView(Ui.topBar(this,"应用缓存",this::finish,null));
        LinearLayout body=Ui.column(this);
        int side=Ui.dp(this,Math.max(16,(getResources().getConfiguration().screenWidthDp-580)/2));
        body.setPadding(side,Ui.dp(this,12),side,Ui.dp(this,28));
        LinearLayout head=Ui.panel(this);
        head.addView(Ui.label(this,"预计可清理",14,Ui.MUTED));
        total=Ui.heading(this,"正在统计…");total.setTextSize(34);total.setTextColor(Ui.ACCENT_DEEP);
        head.addView(Ui.gap(this,6));head.addView(total);head.addView(Ui.gap(this,14));
        notice=Ui.label(this,"",14,Ui.MUTED);head.addView(notice);body.addView(head);
        body.addView(Ui.gap(this,16));LinearLayout detail=Ui.panel(this);
        String[] names={"海报与台标","影视片单","电视频道列表","线路测速记录"};
        for(int i=0;i<names.length;i++){
            LinearLayout row=Ui.row(this);row.setMinimumHeight(Ui.dp(this,46));
            row.addView(Ui.label(this,names[i],15,Ui.TEXT),new LinearLayout.LayoutParams(0,-2,1));
            values[i]=Ui.label(this,"—",14,Ui.MUTED);row.addView(values[i]);detail.addView(row);
        }
        body.addView(detail);body.addView(Ui.gap(this,16));
        body.addView(Ui.label(this,"仅清理以上临时数据，浏览时会重新加载。离线视频、下载任务、片库、观看记录和设置均保留。",14,Ui.MUTED));
        body.addView(Ui.gap(this,22));clear=Ui.primary(this,"清理应用缓存",()->scan(true));
        body.addView(clear,-1,-2);body.addView(Ui.gap(this,10));body.addView(Ui.soft(this,"返回设置",this::finish),-1,-2);
        root.addView(Ui.scroll(this,body),new LinearLayout.LayoutParams(-1,0,1));setContentView(root);scan(false);
    }
    static String size(long bytes){
        String[] unit={"B","KB","MB","GB"};int i=0;double n=bytes;
        while(n>=1024&&i<3){n/=1024;i++;}
        return String.format(Locale.ROOT,i==0?"%.0f %s":"%.2f %s",n,unit[i]);
    }
    private void scan(boolean remove){
        clear.setEnabled(false);clear.setAlpha(.45f);notice.setText(remove?"正在清理…":"按文件及缓存数据大小估算");
        worker.execute(()->{
            boolean ok=!remove||store.clearAppCache(getApplicationContext());
            long[] counts=store.cacheUsage(getApplicationContext());
            runOnUiThread(()->{
                if(isDestroyed()||isFinishing())return;
                long sum=0;
                for(int i=0;i<counts.length;i++){sum+=counts[i];values[i].setText(size(counts[i]));}
                total.setText(size(sum));clear.setEnabled(sum>0);clear.setAlpha(sum>0?1:.45f);
                notice.setText(!ok?"部分缓存未清理，请稍后重试":remove?"清理完成，离线视频已保留":sum==0?"暂无可清理的缓存":"按文件及缓存数据大小估算");
            });
        });
    }
    @Override protected void onDestroy(){worker.shutdown();super.onDestroy();}
}
