package com.wangshaojie.libretv;

import java.io.*;
import java.text.*;
import java.util.*;
import javax.xml.parsers.*;
import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;

/** XMLTV: match exact tvg-id before canonical display names. Keep the schedule in RAM. */
final class TvGuide extends DefaultHandler {
    private static final class Show {
        long start,stop;
        String title="";
    }
    private final Map<String,List<Show>> schedules=new HashMap<>();

    private final Map<String,String> logos=new HashMap<>();
    private final Map<String,List<String>> aliases=new HashMap<>();
    private static final int LIMIT=12*1024*1024;
    static TvGuide read(byte[] bytes,String base)throws Exception{
        if(bytes.length>LIMIT)throw new IOException("large");
        if(bytes.length<2||(bytes[0]&255)!=31||(bytes[1]&255)!=139)
            return parse(new String(bytes,"UTF-8"),base);
        try(InputStream in=new java.util.zip.GZIPInputStream(new ByteArrayInputStream(bytes));
            ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] chunk=new byte[16384];
            for(int n;(n=in.read(chunk))!=-1;){
                if(Thread.currentThread().isInterrupted()||out.size()+n>LIMIT)throw new IOException("cancelled or large");
                out.write(chunk,0,n);
            }
            return parse(out.toString("UTF-8"),base);
        }
    }
    private final SimpleDateFormat format=new SimpleDateFormat("yyyyMMddHHmmss Z",Locale.US);
    private String id="",field="";
    private Show show;
    private int count;
    private final StringBuilder text=new StringBuilder();
    private TvGuide(){format.setLenient(false);}
    static TvGuide parse(String xml,String base)throws Exception{
        TvGuide g=new TvGuide();g.base=base;
        xml=xml.replaceFirst("^\\uFEFF","").replaceFirst("<!DOCTYPE\\s+tv\\s+SYSTEM\\s+['\"]xmltv\\.dtd['\"]\\s*>","");
        if(xml.contains("<!DOCTYPE")||xml.contains("<!ENTITY"))throw new IOException("DTD");
        SAXParserFactory factory=SAXParserFactory.newInstance();
        factory.setValidating(false);
        factory.newSAXParser().parse(new InputSource(new StringReader(xml)),g);
        g.stamps=null;
        if(g.schedules.isEmpty())throw new IOException("no programmes");
        for(List<Show> list:g.schedules.values())Collections.sort(list,(a,b)->Long.compare(a.start,b.start));
        return g;
    }
    private String base;
    @Override public InputSource resolveEntity(String p,String s)throws SAXException{throw new SAXException("external reference");}
    // Parser-local only: neighboring shows frequently share an end/start time.
    private Map<String,Long> stamps=new HashMap<>();
    private static final java.util.regex.Pattern SPACE=java.util.regex.Pattern.compile("\\s+"),
        SHORT=java.util.regex.Pattern.compile("[0-9]{12}([+-][0-9]{4})?"),
        FULL=java.util.regex.Pattern.compile("[0-9]{14}[+-][0-9]{4}");
    private long time(String value){
        if(value==null||value.length()>40)return -1;
        Long cached=stamps.get(value);
        if(cached!=null)return cached;
        long result=parseTime(value);
        if(stamps.size()>=4096)stamps.clear();
        stamps.put(value,result);
        return result;
    }
    private long parseTime(String value){
        if(value==null||value.length()>40)return -1;
        String raw=SPACE.matcher(value.trim()).replaceAll("");
        if(SHORT.matcher(raw).matches())raw=raw.substring(0,12)+"00"+raw.substring(12);
        if(raw.length()==14)raw+="+0000";
        if(!FULL.matcher(raw).matches())return -1;
        try{return format.parse(raw.substring(0,14)+" "+raw.substring(14)).getTime();}
        catch(Exception ignored){return -1;}
    }
    @Override public void startElement(String uri,String local,String name,Attributes a)throws SAXException{
        if(Thread.currentThread().isInterrupted())throw new SAXException("cancel");
        if(name.equals("channel"))id=a.getValue("id");
        else if(name.equals("programme")){
            if(++count>80000)throw new SAXException("large");
            id=a.getValue("channel");show=new Show();show.start=time(a.getValue("start"));show.stop=time(a.getValue("stop"));
        }else if(name.equals("icon")&&show==null&&id!=null&&!id.isEmpty()&&a.getValue("src")!=null&&!a.getValue("src").trim().isEmpty()){
            String url=Catalog.httpUrl(a.getValue("src"),base);if(url!=null)logos.put(id,url);
        }else if(name.equals("title")||name.equals("display-name")){field=name;text.setLength(0);}
    }
    @Override public void characters(char[] ch,int start,int len){
        if(!field.isEmpty()&&text.length()<120)text.append(ch,start,Math.min(len,120-text.length()));
    }
    @Override public void endElement(String uri,String local,String name){
        if(field.equals(name)){
            String value=text.toString().trim().replaceAll("\\s+"," ");field="";
            if(name.equals("title")&&show!=null&&show.title.isEmpty())show.title=value;
            else if(name.equals("display-name")&&show==null&&id!=null){
                String key=Television.canonical(value);
                if(!key.isEmpty()&&!id.isEmpty()){
                    List<String> entries=aliases.get(key);
                    if(entries==null){entries=new ArrayList<>();aliases.put(key,entries);}
                    if(entries.size()<12&&!entries.contains(id))entries.add(id);
                }
            }
        }
        if(name.equals("programme")){
            if(show!=null&&show.start>=0&&!show.title.isEmpty()&&id!=null&&!id.isEmpty()){
                List<Show> list=schedules.get(id);
                if(list==null){list=new ArrayList<>();schedules.put(id,list);}
                list.add(show);
            }
            show=null;id="";
        }else if(name.equals("channel"))id="";
    }
    private List<String> keys(Catalog.Item item){
        List<String> result=new ArrayList<>();
        if(!item.tvId.isEmpty())result.add(item.tvId);
        List<String> names=aliases.get(item.title);
        if(names!=null)for(String name:names)if(!result.contains(name))result.add(name);
        if(!result.contains(item.title))result.add(item.title);
        return result;
    }
    String logo(Catalog.Item item){
        for(String key:keys(item))if(logos.containsKey(key))return logos.get(key);
        return null;
    }
    String info(Catalog.Item item,long now){
        String upcoming="",playing="";
        for(String key:keys(item)){
            String result=describe(schedules.get(key),now);
            if(result.startsWith("正在播")){
                if(result.contains("\n"))return result;
                if(playing.isEmpty())playing=result;
            }else if(upcoming.isEmpty())upcoming=result;
            if(!result.isEmpty()&&key.equals(item.tvId))return result;
        }
        return playing.isEmpty()?upcoming:playing;
    }
    private final SimpleDateFormat date=new SimpleDateFormat("yyyyMMdd",Locale.US),
        clock=new SimpleDateFormat("HH:mm",Locale.US),dated=new SimpleDateFormat("MM/dd HH:mm",Locale.US);
    private synchronized String nextTime(long now,long start){
        TimeZone zone=TimeZone.getDefault();
        date.setTimeZone(zone);clock.setTimeZone(zone);dated.setTimeZone(zone);
        Date next=new Date(start);
        return (date.format(new Date(now)).equals(date.format(next))?clock:dated).format(next);
    }
    private String describe(List<Show> list,long now){
        if(list==null)return "";
        int lo=0,hi=list.size();
        while(lo<hi){int mid=(lo+hi)>>>1;if(list.get(mid).start<=now)lo=mid+1;else hi=mid;}
        Show current=lo==0?null:list.get(lo-1),next=lo==list.size()?null:list.get(lo);
        String result="";
        if(current!=null&&(current.stop>now||current.stop<0&&next!=null))result="正在播  "+current.title;
        if(next!=null){
            result+=(result.isEmpty()?"":"\n")+"下一档  "+nextTime(now,next.start)+"  "+next.title;
        }
        return result;
    }
}
