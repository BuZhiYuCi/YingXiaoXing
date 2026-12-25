package com.wangshaojie.libretv;

import android.app.*;
import android.content.Intent;
import androidx.media3.exoplayer.offline.*;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.media3.exoplayer.scheduler.Scheduler;
import java.util.List;

@androidx.media3.common.util.UnstableApi
public final class PlanetService extends DownloadService {
    private static final String CHANNEL="planet.downloads";
    public PlanetService(){super(33,1000,CHANNEL,R.string.download_channel,0);}
    @Override protected DownloadManager getDownloadManager(){return Offline.manager(this);}
    @Override protected Scheduler getScheduler(){return null;}
    @Override protected Notification getForegroundNotification(List<Download> jobs,int requirements){
        PendingIntent p=PendingIntent.getActivity(this,0,new Intent(this,OfflineActivity.class),
            PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        String speed=DownloadRate.total(jobs);
        return new DownloadNotificationHelper(this,CHANNEL).buildProgressNotification(this,
            android.R.drawable.stat_sys_download,p,speed.isEmpty()?"影小星 · 离线缓存":"离线缓存 · "+speed,jobs,requirements);
    }
    @Override public void onTimeout(int id,int type){
        getDownloadManager().pauseDownloads();
        stopSelf();
    }
}
