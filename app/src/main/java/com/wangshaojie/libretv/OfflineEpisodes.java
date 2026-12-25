package com.wangshaojie.libretv;

import java.util.*;
import java.util.regex.*;

/** Only orders a local view. Never rewrites the queue or drops alternate downloads. */
final class OfflineEpisodes {
    private static final Pattern SEASON=Pattern.compile("(?i)^(?:S *([0-9]{1,3}) *E|第 *([0-9]{1,3}) *季 *第?) *([0-9]{1,5}) *(?:集|话|期)?$");
    private static final int STEP=100000;
    static int order(Catalog.Item item){
        int number=Rules.number(item);
        if(number>=0)return number;
        Matcher m=SEASON.matcher(Catalog.episodeTitle(item).trim());
        if(!m.matches())return Integer.MAX_VALUE;
        int season=Integer.parseInt(m.group(1)==null?m.group(2):m.group(1));
        return (season+1)*STEP+Integer.parseInt(m.group(3));
    }
    static int sort(List<Catalog.Item> items,int at){
        Catalog.Item chosen=items.get(at);
        Map<Catalog.Item,Integer> positions=new IdentityHashMap<>();
        for(Catalog.Item item:items)positions.put(item,order(item));
        Collections.sort(items,(a,b)->Integer.compare(positions.get(a),positions.get(b)));
        return items.indexOf(chosen);
    }
    static final int END=-1,GAP=-2,AMBIGUOUS=-3;
    static int next(List<Catalog.Item> items,int at){
        Catalog.Item current=items.get(at);
        int here=order(current);
        if(here==Integer.MAX_VALUE||current.live)return END;
        int best=END,score=-1;
        boolean later=false;
        for(int i=at+1;i<items.size();i++){
            Catalog.Item candidate=items.get(i);
            int key=order(candidate);
            if(key/STEP!=here/STEP)break;
            if(key<=here||candidate.live||current.url.equals(candidate.url))continue;
            if(!current.source.equals(candidate.source)||!current.vodId.equals(candidate.vodId)
                ||!current.year.equals(candidate.year)||!Catalog.seriesTitle(current).equals(Catalog.seriesTitle(candidate)))continue;
            if(key!=here+1){later=true;break;}
            int rank=(!current.line.isEmpty()&&current.line.equals(candidate.line)?2:0)
                +(!current.trackLabel.isEmpty()&&current.trackLabel.equals(candidate.trackLabel)?1:0);
            if(rank>score){best=i;score=rank;}
            else if(rank==score)best=AMBIGUOUS;
        }
        return best==END&&later?GAP:best;
    }
    static String label(Catalog.Item ep){
        String suffix=ep.line;
        if(!ep.trackLabel.isEmpty())suffix+=(suffix.isEmpty()?"":" · ")+ep.trackLabel;
        return ep.title+(suffix.isEmpty()?"":"  ·  "+suffix);
    }
}
