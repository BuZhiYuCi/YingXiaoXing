package com.wangshaojie.libretv;
import java.util.*;
import java.util.regex.*;

/** 在节目进入列表、缓存和批量检测前匹配正式电视频道，未知条目默认不显示。 */
final class Television {
    private static final Pattern CENTRAL=Pattern.compile("^(?:CCTV|央视|中央)(1[0-7]|[1-9])([+＋]?)(?:综合|财经|综艺|中文国际|体育赛事|体育|电影|国防军事|军事农业|电视剧|纪录|科教|戏曲|社会与法|新闻|少儿|音乐|奥林匹克|农业农村|亚洲|欧洲|ASIA|EUROPE|AMERICA)?(?:频道|台)?$");
    private static final String[] PROVINCES=("北京 天津 河北 山西 内蒙古 辽宁 吉林 黑龙江 上海 江苏 浙江 安徽 福建 江西 山东 河南 湖北 湖南 广东 广西 海南 重庆 四川 贵州 云南 西藏 陕西 甘肃 青海 宁夏 新疆 深圳 东方 东南 厦门 三沙 兵团 大湾区 延边 海峡 农林 山东教育 吉林教育 卡酷少儿 金鹰卡通").split(" ");
    private static final String[] ENGLISH=("BEIJING TIANJIN HEBEI SHANXI INNERMONGOLIA LIAONING JILIN HEILONGJIANG SHANGHAI JIANGSU ZHEJIANG ANHUI FUJIAN JIANGXI SHANDONG HENAN HUBEI HUNAN GUANGDONG GUANGXI HAINAN CHONGQING SICHUAN GUIZHOU YUNNAN TIBET SHAANXI GANSU QINGHAI NINGXIA XINJIANG SHENZHEN DRAGON").split(" ");
    private static final Pattern REGION=Pattern.compile("^(北京|湖北|湖南|武汉|长沙|广东|上海|浙江|江苏|四川|重庆|河南|山东|安徽|杭州|南京|广州|深圳|苏州|天津|福建|成都|江西|云南|陕西)(?:电视台|广播电视台)?(新闻综合|新闻|综合|公共|都市|经视|经济|影视|体育|少儿|科教|教育|法治|生活|文化|财经|娱乐|民生)(?:频道|台)?$");
    // Specific regional TV names only. Do not accept arbitrary "news" or radio streams.
    private static final Set<String> LOCAL=new HashSet<>(Arrays.asList((
        "东阳影视生活 南国都市 福州少儿 七台河新闻综合 上虞新闻综合 东莞新闻综合 中国蓝新闻 九台综合 云和新闻综合 "+
        "余姚新闻综合 余姚综合 余杭综合 兰溪新闻综合 嵊州新闻综合 嵊泗综合 平湖新闻综合 庆元新闻综合 庆元综合 "+
        "开化新闻综合 德惠综合 文成新闻综合 文成综合 新昌新闻综合 新昌生活 松阳综合 武义新闻综合 永嘉新闻综合 "+
        "汪清综合 洞头综合 浙江公共新闻 浙江教科 浙江经济生活 浙江钱江都市 湖州公共民生 湖州文化娱乐 湖州新闻综合 "+
        "缙云新闻综合 缙云综合 舒兰新闻综合 苍南新闻综合 萧山新闻综合 萧山生活 萧山综合 衢江新闻综合 诸暨新闻综合 "+
        "象山新闻综合 辉南新闻综合 遂昌综合 黑龙江文体 黑龙江都市 龙泉新闻综合 龙游新闻综合 龙游生活娱乐 "+
        "珲春新闻 舒兰新闻 辉南新闻").split(" ")));
    static List<Catalog.Item> merge(Collection<List<Catalog.Item>> groups,org.json.JSONObject health){
        Map<String,List<Catalog.Item>> byName=new LinkedHashMap<>();
        Set<String> seen=new HashSet<>();
        for(List<Catalog.Item> group:groups)for(Catalog.Item row:group){
            if(!row.live||!seen.add(row.title+"\n"+row.url))continue;
            List<Catalog.Item> routes=byName.get(row.title);
            if(routes==null){routes=new ArrayList<>();byName.put(row.title,routes);}
            if(routes.size()<16)routes.add(row);
        }
        List<Catalog.Item> out=new ArrayList<>();
        for(List<Catalog.Item> routes:byName.values()){
            Collections.sort(routes,(a,b)->Integer.compare(rank(a,health),rank(b,health)));
            Catalog.Item first=Catalog.Item.from(routes.get(0).json());
            for(int i=1;i<routes.size();i++){
                Catalog.Item alt=routes.get(i);
                if(first.poster.isEmpty())first.poster=alt.poster;
                if(first.tvId.isEmpty())first.tvId=alt.tvId;
                first.tvRoutes.add(alt);
            }
            out.add(first);
        }
        Collections.sort(out,(a,b)->Integer.compare(order(a.title),order(b.title)));
        return out;
    }
    private static int rank(Catalog.Item item,org.json.JSONObject health){
        org.json.JSONObject j=health.optJSONObject(item.url);
        return j==null?1:j.optBoolean("ok")?0:2;
    }
    static List<Catalog.Item> recent(List<Catalog.Item> items,List<Catalog.Item> history){
        Map<String,Catalog.Item> available=new HashMap<>();
        for(Catalog.Item it:items)available.put(it.title,it);
        List<Catalog.Item> result=new ArrayList<>();
        for(Catalog.Item it:history)if(it.live){
            Catalog.Item found=available.remove(canonical(it.title));
            if(found!=null)result.add(found);
        }
        return result;
    }
    static int swipe(float dx,float dy,float density){
        return Math.abs(dy)>=64*density&&Math.abs(dy)>1.4f*Math.abs(dx)?dy<0?1:-1:0;
    }
    static String delay(long offset){
        return offset<0?"":"  ·  约落后 "+Math.round(offset/1000d)+" 秒";
    }
    static int order(String title){
        if(title.startsWith("CCTV-"))try{return Integer.parseInt(title.substring(5).replace("+",""));}catch(NumberFormatException ignored){}
        if(title.startsWith("CCTV")||title.startsWith("CGTN"))return 20;
        return title.endsWith("卫视")?30:40;
    }
    static String canonical(String raw){
        String s=raw.toUpperCase(Locale.ROOT).trim();
        if(s.matches(".*(轮播|直播间|网络|解说|影迷|解码|测试|回看|回放|点播|合集|直播秀|RADIO|GEO-BLOCKED|NOT 24/7).*"))return "";
        s=s.replaceAll("\\((?:\\d+[PI]|HD|4K|8K)\\)|\\[\\d+[PI]\\]|[\\s·_\\-－]","")
            .replaceFirst("^BRTV","").replaceAll("(?:超高清|高清|标清|蓝光|UHD|FHD|HD|SD|1080P|720P|IPV[46])$","");
        if(LOCAL.contains(s))return s;
        if(s.equals("CCTV4(亚洲)")||s.equals("CCTV4（亚洲）"))return "CCTV-4";
        if(s.equals("CCTV4(欧洲)")||s.equals("CCTV4（欧洲）"))return "CCTV-4欧洲";
        if(s.equals("CCTV4(美洲)")||s.equals("CCTV4（美洲）"))return "CCTV-4美洲";
        if(s.equals("CCTV4K")||s.equals("CCTV8K"))return s;
        s=s.replaceFirst("(?:4K|8K)$","");
        Matcher m=CENTRAL.matcher(s);
        if(m.matches()){
            if(m.group(1).equals("4")&&s.matches(".*(欧洲|EUROPE|AMERICA).*"))return s.contains("AMERICA")?"CCTV-4美洲":"CCTV-4欧洲";
            return "CCTV-"+m.group(1)+(m.group(2).isEmpty()?"":"+");
        }
        if(s.matches("CCTV4(欧洲|美洲)"))return "CCTV-4"+s.substring(5);
        if(s.equals("CGTNRUSSIAN"))return "CGTN俄语";
        if(s.equals("CGTNFRANCAIS"))return "CGTN法语";
        if(s.equals("CGTNESPANOL"))return "CGTN西语";
        if(s.equals("CGTNARABIC"))return "CGTN阿语";
        if(s.equals("CGTNDOCUMENTARY"))return "CGTN纪录";
        if(s.matches("CGTN(英语|中文|西语|法语|俄语|阿语|纪录|DOCUMENTARY|ENGLISH)?"))return s;
        for(String region:PROVINCES)if(s.equals(region+"卫视"))return s;
        for(int i=0;i<ENGLISH.length;i++)if(s.equals(ENGLISH[i]+"TV")||s.equals(ENGLISH[i]+"SATELLITETV"))return PROVINCES[i]+"卫视";
        Matcher local=REGION.matcher(s);
        if(local.matches())return local.group(1)+local.group(2);
        if(s.matches("凤凰(资讯|中文|香港)台?|金鹰卡通|卡酷少儿|湖南金鹰纪实|五星体育|CETV[1-4]|CCTV(第一剧场|怀旧剧场|文化精品|风云足球)"))return s;
        return "";
    }
    private static final String GNTV="https://raw.githubusercontent.com/YueChan/Live/main/GNTV.m3u";
    private static final String IPV6="https://raw.githubusercontent.com/fanmingming/live/main/tv/m3u/ipv6.m3u";
    static boolean extra(String url){return GNTV.equals(url)||IPV6.equals(url);}
    // Restrict mixed public lists to TV names and reviewed distribution hosts, never relay arbitrary entries.
    private static final Set<String> TV_HOSTS=new HashSet<>(Arrays.asList(
        "srs.iyb983.cn","live.qthnews.org.cn","stream.sun0769.com","hzcm-live.media.hugd.com",
        "stream5.jlntv.cn","stream8.jlntv.cn","stream10.jlntv.cn","stream11.jlntv.cn",
        "liveplay-srs.voc.com.cn","cdn4.skygo.mn","ali-m-l.cztv.com","hlsal-ldvt.qing.mgtv.com",
        "l.cztvcloud.com","bp-resource-dfl.bestv.cn","live.zohi.tv","idclive.hljtv.com",
        "play1-qk.nmtv.cn","tencentplay.gztv.com","restream.pdtvhd.com","hlspackager.akamaized.net",
        "ali-xwl.cztv.com","arabic-liveali.cgtn.com","english-livebkali.cgtn.com","espanol-liveali.cgtn.com",
        "francais-liveali.cgtn.com","live-auth.51kandianshi.com","live.gstv.com.cn","livessws.hnntv.cn",
        "nklive.nbs.cn","russian-liveali.cgtn.com","shangyan-livod-cdn.cmsrict.com","tencent-live.setv.sh.cn"));
    // 自定义订阅也必须符合电视频道名称规则，但保留用户自己的线路。
    static List<Catalog.Item> parse(String text,String source){
        return channels(Catalog.m3u(text,source),source);
    }
    static List<Catalog.Item> channels(List<Catalog.Item> raw,String source){
        List<Catalog.Item> filtered=select(raw);
        if(!extra(source)&&!source.equals("https://live.zbds.top/tv/iptv4.m3u")&&
           !source.equals("https://raw.githubusercontent.com/iptv-org/iptv/master/streams/cn.m3u"))return filtered;
        List<Catalog.Item> result=new ArrayList<>();Set<String> seen=new HashSet<>();
        for(Catalog.Item item:filtered){
            String host;
            try{host=new java.net.URI(item.url).getHost();}catch(Exception e){continue;}
            if(host==null||!seen.add(item.url))continue;
            if(host.equals("espanol-liveali.cgtn.com")&&!item.title.equals("CGTN西语"))continue;
            if(TV_HOSTS.contains(host.toLowerCase(Locale.ROOT))||
                    IPV6.equals(source)&&host.replace("[","").replace("]","").equalsIgnoreCase("2409:8087:8:21::18"))
                result.add(item);
        }
        return result;
    }
    static List<Catalog.Item> select(List<Catalog.Item> input){
        List<Catalog.Item> out=new ArrayList<>();
        for(Catalog.Item i:input){
            String name=canonical(i.title);if(name.isEmpty())continue;
            i.title=name;i.group=name.startsWith("CCTV")||name.startsWith("CGTN")?"央视":name.endsWith("卫视")?"卫视":"地方台";
            out.add(i);
        }
        return out;
    }
}
