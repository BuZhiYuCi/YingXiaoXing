package com.wangshaojie.libretv;

import java.util.*;
import org.json.*;

@androidx.media3.common.util.UnstableApi
final class SearchTools {
    static String key(Catalog.Item item){
        String title=Catalog.titleKey(item.title);
        String type=Catalog.titleKey(item.category);
        if(type.matches(".*(连续剧|电视剧|国产剧|日剧|韩剧|欧美剧|港台剧|剧集|大陆剧)$"))type="剧集";
        else if(type.contains("电影")||type.endsWith("片")&&!type.contains("动画")&&!type.contains("纪录"))type="电影";
        String fallback=item.year.isEmpty()?item.source+"#"+item.vodId:"";
        return new JSONArray(Arrays.asList(title,item.year.trim(),type,fallback)).toString();
    }
    static void sort(List<Catalog.Item> results,int mode,String term){
        String q=Catalog.titleKey(term);
        Collections.sort(results,(a,b)->{
            if(mode==1)return b.year.compareTo(a.year);
            if(mode==2)return b.updated.compareTo(a.updated);
            String x=Catalog.titleKey(a.title),y=Catalog.titleKey(b.title);
            int byScore=Integer.compare(score(x,q),score(y,q));
            return byScore!=0?byScore:Integer.compare(x.length(),y.length());
        });
    }
    private static int score(String title,String q){
        return title.equals(q)?0:title.startsWith(q)?1:title.contains(q)?2:3;
    }
    static List<String> suggest(Store store,String query){
        return suggest(store,query,Collections.emptyList());
    }
    static List<String> suggest(Store store,String query,Collection<String> recent){
        Set<String> names=new LinkedHashSet<>();
        JSONArray terms=store.array("searches");
        for(int n=0;n<terms.length();n++)names.add(terms.optString(n));
        for(String k:new String[]{"favorites","history"})for(Catalog.Item it:store.items(k))
            if(!it.live)names.add(Catalog.seriesTitle(it));
        names.addAll(recent);
        for(String type:new String[]{"movie","tv"})for(String tag:new String[]{"热门","最新","经典","豆瓣高分","华语","欧美","动画","日剧","韩剧","美剧","纪录片"})
            for(Catalog.Item it:store.cached(Discover.key(type,tag)))names.add(it.title);
        String term=Catalog.titleKey(query);
        boolean roman=term.matches("[a-z0-9]+");
        List<String> found=new ArrayList<>();
        for(String name:names){
            if(Thread.currentThread().isInterrupted())break;
            if(name.isEmpty()||name.length()>160)continue;
            if(Catalog.titleKey(name).contains(term)||roman&&(
                    android.os.Build.VERSION.SDK_INT>=29&&Roman.matches(name,term)
                    ||Mandarin.matches(store.assets,name,term)))found.add(name);
            if(found.size()==7)break;
        }
        return found;
    }
    @android.annotation.TargetApi(29)
    static final class Roman {
        private static android.icu.text.Transliterator converter;
        static synchronized boolean matches(String title,String query){
            try{
                if(converter==null)converter=android.icu.text.Transliterator.getInstance("Han-Latin; Latin-ASCII");
                String text=converter.transliterate(title).toLowerCase(Locale.ROOT);
                StringBuilder initials=new StringBuilder();
                for(String word:text.split("[^a-z0-9]+"))if(!word.isEmpty())initials.append(word.charAt(0));
                return text.replaceAll("[^a-z0-9]","").contains(query.replace("lv","lu").replace("nv","nu"))||initials.toString().contains(query);
            }catch(RuntimeException unavailable){return false;}
        }
    }
    static boolean available(Catalog.Item item,Probe.Session probe){
        return available(item,probe,Integer.MAX_VALUE);
    }
    static boolean available(Catalog.Item item,Probe.Session probe,int limit){
        if(item.vodId.isEmpty())return false;
        try{
            String detail=probe.text(MainActivity.cmsUrl(item.source,"videolist","ids",item.vodId));
            for(List<Catalog.Item> route:Catalog.episodes(detail,item.source,item.sourceName).values()){
                if(route.isEmpty()||probe.cancelled())continue;
                Catalog.Item ep=route.get(0);
                if(!item.vodId.equals(ep.vodId)||!Catalog.titleKey(item.title).equals(Catalog.titleKey(Catalog.seriesTitle(ep))))continue;
                if(!item.year.isEmpty()&&!ep.year.isEmpty()&&!item.year.equals(ep.year))continue;
                if(probe.check(ep,false).ok)return true;
                if(--limit<=0)break;
            }
        }catch(Exception ignored){}
        return false;
    }
}
