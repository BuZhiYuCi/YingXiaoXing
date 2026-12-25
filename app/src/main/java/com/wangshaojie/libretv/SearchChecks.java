package com.wangshaojie.libretv;

import android.content.Context;
import android.net.ConnectivityManager;
import java.util.*;

@androidx.media3.common.util.UnstableApi
final class SearchChecks {
    static boolean allowed(Context context){
        try{
            ConnectivityManager net=(ConnectivityManager)context.getSystemService(Context.CONNECTIVITY_SERVICE);
            return net!=null&&DownloadTraffic.wifi(context)&&!net.isActiveNetworkMetered();
        }catch(RuntimeException unavailable){return false;}
    }
    static List<Catalog.Item> distinct(List<Catalog.Item> choices){
        Map<String,Catalog.Item> unique=new LinkedHashMap<>();
        for(Catalog.Item item:choices){
            Catalog.Item first=unique.get(item.source);
            if(first==null||first.vodId.isEmpty())unique.put(item.source,item);
        }
        return new ArrayList<>(unique.values());
    }
    static String label(int good,int tested,int total){
        if(tested==0)return total+" 源 · 未测";
        return good+" 可达 · "+(tested<total?"测 "+tested+"/"+total:"已测 "+tested);
    }
    static final class Job {
        final String key;
        final List<Catalog.Item> choices;
        final int total;
        Job(Catalog.Item card,List<Catalog.Item> group){
            key=SearchTools.key(card);
            choices=distinct(group);total=choices.size();
            for(Iterator<Catalog.Item> it=choices.iterator();it.hasNext();)if(it.next().vodId.isEmpty())it.remove();
        }
        String run(Probe.Session session,boolean automatic){
            int tested=0,good=0;
            for(Catalog.Item candidate:choices){
                if(session.cancelled()||Thread.currentThread().isInterrupted())return null;
                if(SearchTools.available(candidate,session,automatic?2:Integer.MAX_VALUE))good++;
                if(session.cancelled()||Thread.currentThread().isInterrupted())return null;
                tested++;
                if(automatic&&tested==2)break;
            }
            return label(good,tested,total);
        }
    }
}
