package com.wangshaojie.libretv;

import android.content.*;
import android.net.*;
import android.os.*;
import androidx.media3.datasource.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.ThreadPoolExecutor;

/** One shared budget for all segment requests; short transfers never drive the ramp. */
@androidx.media3.common.util.UnstableApi
final class DownloadTraffic {
    static final class Budget {
        int size,limit,healthy;
        long cooldown,baseline;
        synchronized int configure(boolean unmetered){
            int max=unmetered?16:4;
            if(limit!=max){
                limit=max;size=unmetered?10:4;healthy=0;cooldown=0;baseline=0;
            }
            return size;
        }
        synchronized int sample(long now,long bytes,long millis,boolean error){
            if(error||millis>=6000){
                if(now>=cooldown){size=Math.max(2,size/2);cooldown=now+8000;baseline=0;healthy=0;}
            }else if(bytes>=8192&&now>=cooldown){
                long speed=bytes*1000/Math.max(1,millis);
                if(baseline>0&&speed<baseline/3){
                    size=Math.max(2,size-2);healthy=0;cooldown=now+3000;baseline=0;
                }else{
                    baseline=baseline==0?speed:(baseline*3+speed)/4;
                    if(++healthy>=4){size=Math.min(limit,size+2);healthy=0;}
                }
            }
            return size;
        }
    }
    private static final Budget budget=new Budget();
    private static volatile boolean wifiOnly;
    private static volatile boolean blocked;
    static boolean waiting(){return wifiOnly&&blocked;}
    static boolean wifi(Context app){
        try{
            ConnectivityManager net=(ConnectivityManager)app.getSystemService(Context.CONNECTIVITY_SERVICE);
            if(net==null)return false;
            if(Build.VERSION.SDK_INT>=23){
                NetworkCapabilities c=net.getNetworkCapabilities(net.getActiveNetwork());
                if(c!=null)return c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
            }
            NetworkInfo info=net.getActiveNetworkInfo();
            return info!=null&&info.isConnected()&&info.getType()==ConnectivityManager.TYPE_WIFI;
        }catch(RuntimeException unavailable){return false;}
    }
    private static BroadcastReceiver receiver;
    static synchronized void monitor(Context context,boolean enabled){
        Context app=context.getApplicationContext();
        wifiOnly=enabled;
        if(enabled&&receiver==null){
            receiver=new BroadcastReceiver(){
                @Override public void onReceive(Context c,Intent intent){refresh(app);}
            };
            app.registerReceiver(receiver,new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION));
        }else if(!enabled&&receiver!=null){
            app.unregisterReceiver(receiver);receiver=null;
        }
        refresh(app);
    }
    static void refresh(Context c){
        boolean before=blocked;
        blocked=wifiOnly&&!wifi(c);
        if(Offline.queue!=null&&before!=blocked)Offline.queue.schedule();
    }
    static final class Factory implements DataSource.Factory {
        final ThreadPoolExecutor pool;
        final Context app;
        final DefaultHttpDataSource.Factory http;
        Factory(Context c,ThreadPoolExecutor workers,DefaultHttpDataSource.Factory source,boolean unmetered){
            app=c;pool=workers;http=source;
            pool.setCorePoolSize(budget.configure(unmetered));
        }
        public Stream createDataSource(){return new Stream(this);}
    }
    static final class Stream implements DataSource {
        private final DownloadTraffic.Factory factory;
        private final DefaultHttpDataSource delegate;
        private long bytes,start;
        private boolean failed,opened;
        Stream(DownloadTraffic.Factory f){factory=f;delegate=f.http.createDataSource();}
        public Uri getUri(){return delegate.getUri();}
        public Map<String,List<String>> getResponseHeaders(){return delegate.getResponseHeaders();}
        public int getResponseCode(){return delegate.getResponseCode();}
        public void addTransferListener(TransferListener listener){delegate.addTransferListener(listener);}
        private void gate()throws IOException{
            if(waiting())throw new IOException("等待 Wi-Fi");
        }
        private void report(boolean failure){
            int size=budget.sample(SystemClock.elapsedRealtime(),bytes,(System.nanoTime()-start)/1000000L,failure);
            if(factory.pool.getCorePoolSize()!=size)factory.pool.setCorePoolSize(size);
        }
        public long open(DataSpec spec)throws IOException{
            opened=false;failed=false;bytes=0;
            if(wifiOnly&&!wifi(factory.app)){
                blocked=true;
                new Handler(Looper.getMainLooper()).post(()->{if(Offline.queue!=null)Offline.queue.schedule();});
            }
            gate();start=System.nanoTime();
            try{long n=delegate.open(spec);opened=true;return n;}
            catch(IOException e){
                if(!Thread.currentThread().isInterrupted())report(true);
                throw e;
            }
        }
        public int read(byte[] b,int off,int length)throws IOException{
            gate();
            try{int n=delegate.read(b,off,length);if(n>0)bytes+=n;return n;}
            catch(IOException e){failed=true;throw e;}
        }
        public void close()throws IOException{
            try{delegate.close();}finally{
                if(opened&&!waiting()&&!Thread.currentThread().isInterrupted())report(failed);
                opened=false;
            }
        }
    }
}
