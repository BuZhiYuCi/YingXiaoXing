package com.wangshaojie.libretv;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.nio.charset.StandardCharsets;
import android.app.Activity;
import android.net.Network;
import android.net.ConnectivityManager;
import android.os.Build;
import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;


/** Explicit, local-only UPnP MediaRenderer discovery and AVTransport control. */
@androidx.media3.common.util.UnstableApi
final class LivingRoom {
    static final String TRANSPORT="urn:schemas-upnp-org:service:AVTransport:";
    static final class Screen {
        final String name,type;
        final URL address;
        Screen(String label,String type,URL endpoint){name=label;this.type=type;address=endpoint;}
    }
    private final Activity owner;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile DatagramSocket socket;
    private volatile HttpURLConnection connection;
    private volatile boolean closed;
    private boolean busy;
    private Screen active;
    private Network chosenNetwork;
    private Network currentNetwork(){
        ConnectivityManager cm=(ConnectivityManager)owner.getSystemService(Activity.CONNECTIVITY_SERVICE);
        return Build.VERSION.SDK_INT>=23?cm.getActiveNetwork():null;
    }
    LivingRoom(Activity a){owner=a;}
    void close(){
        closed=true;worker.shutdownNow();
        DatagramSocket s=socket;if(s!=null)s.close();
        HttpURLConnection c=connection;if(c!=null)new Thread(c::disconnect,"cast-close").start();
    }
    static boolean allowed(URL target,InetAddress peer){
        return peer instanceof Inet4Address&&peer.isSiteLocalAddress()&&target.getHost().equals(peer.getHostAddress())
            &&target.getUserInfo()==null&&"http".equals(target.getProtocol())&&target.getPort()!=0&&target.getPort()<=65535;
    }
    static URL location(String response,InetAddress peer)throws Exception{
        if(!response.startsWith("HTTP/1.1 200 ")&&!response.startsWith("HTTP/1.0 200 "))return null;
        for(String line:response.split("\r?\n")){
            int colon=line.indexOf(':');
            if(colon>0&&line.substring(0,colon).trim().equalsIgnoreCase("location")){
                URL loc=new URL(line.substring(colon+1).trim());return allowed(loc,peer)?loc:null;
            }
        }
        return null;
    }
    static Screen parse(String text,URL location,InetAddress peer)throws Exception{
        if(!allowed(location,peer)||text.contains("<!DOCTYPE")||text.contains("<!ENTITY"))return null;
        XmlPullParser xml=Xml.newPullParser();
        xml.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL,false);
        xml.setInput(new StringReader(text));
        String name="",type="",path="",base="";boolean service=false;
        String selectedType="",selectedPath="";
        for(int event=xml.getEventType();event!=XmlPullParser.END_DOCUMENT;event=xml.next()){
            if(xml.getDepth()>40)return null;
            String tag=xml.getName();
            if(event==XmlPullParser.START_TAG){
                if("friendlyName".equals(tag)&&name.isEmpty())name=xml.nextText().trim();
                else if("URLBase".equals(tag))base=xml.nextText().trim();
                else if("service".equals(tag)){service=true;path="";type="";}
                else if(service&&"serviceType".equals(tag))type=xml.nextText().trim();
                else if(service&&"controlURL".equals(tag))path=xml.nextText().trim();
            }else if(event==XmlPullParser.END_TAG&&"service".equals(tag)){
                service=false;
                if(type.matches(TRANSPORT+"[1-9][0-9]?")&&!path.isEmpty()){selectedType=type;selectedPath=path;}
            }
        }
        if(selectedPath.isEmpty())return null;
        URL root=base.isEmpty()?location:new URL(base);
        if(!allowed(root,peer))return null;
        URL endpoint=new URL(root,selectedPath);
        if(!allowed(endpoint,peer))return null;
        name=name.replaceAll("[\\p{Cntrl}\\u202a-\\u202e\\u2066-\\u2069]"," ").trim();
        return new Screen(name.isEmpty()?"电视":name.substring(0,Math.min(48,name.length())),selectedType,endpoint);
    }
    private String exchange(URL url,String action,byte[] body)throws IOException{
        if(closed||Thread.currentThread().isInterrupted())throw new InterruptedIOException();
        Network net=chosenNetwork;
        if(net!=null&&!net.equals(currentNetwork()))throw new IOException("Wi-Fi changed");
        HttpURLConnection c=(HttpURLConnection)(Build.VERSION.SDK_INT<23||net==null?url.openConnection(Proxy.NO_PROXY):net.openConnection(url,Proxy.NO_PROXY));connection=c;
        try{
            c.setConnectTimeout(1600);
            c.setReadTimeout(body==null?1600:4000);c.setInstanceFollowRedirects(false);c.setUseCaches(false);
            if(body!=null){
                c.setRequestMethod("POST");c.setDoOutput(true);c.setFixedLengthStreamingMode(body.length);
                c.setRequestProperty("Content-Type","text/xml; charset=\"utf-8\"");
                c.setRequestProperty("SOAPAction","\""+action+"\"");
                try(OutputStream out=c.getOutputStream()){out.write(body);}
            }
            int code=c.getResponseCode();
            if(code<200||code>=300)throw new IOException("TV "+code);
            try(InputStream in=c.getInputStream();ByteArrayOutputStream buffer=new ByteArrayOutputStream()){
                byte[] chunk=new byte[4096];long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
                for(int n;(n=in.read(chunk))!=-1;){
                    if(closed||buffer.size()+n>262144||System.nanoTime()>until)throw new IOException();
                    buffer.write(chunk,0,n);
                }
                String text=buffer.toString("UTF-8");
                if(body!=null&&(text.contains(":Fault")||text.contains("<Fault")))throw new IOException("UPnP fault");
                return text;
            }
        }finally{connection=null;c.disconnect();}
    }
    private List<Screen> discover()throws Exception{
        if(!DownloadTraffic.wifi(owner))throw new IOException("Wi-Fi");
        Network network=currentNetwork();chosenNetwork=network;
        Map<InetAddress,URL> locations=new LinkedHashMap<>();
        try(DatagramSocket s=new DatagramSocket()){
            socket=s;if(Build.VERSION.SDK_INT>=22&&network!=null)network.bindSocket(s);
            String request="M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n";
            byte[] payload=request.getBytes(StandardCharsets.US_ASCII);
            DatagramPacket query=new DatagramPacket(payload,payload.length,InetAddress.getByName("239.255.255.250"),1900);
            s.send(query);s.send(query);s.setSoTimeout(450);
            long end=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(2800);
            while(!closed&&System.nanoTime()<end&&locations.size()<10){
                DatagramPacket res=new DatagramPacket(new byte[4096],4096);
                try{s.receive(res);}catch(SocketTimeoutException wait){continue;}
                try{
                    InetAddress peer=res.getAddress();
                    URL loc=location(new String(res.getData(),0,res.getLength(),StandardCharsets.US_ASCII),peer);
                    if(loc!=null)locations.put(peer,loc);
                }catch(Exception invalid){}
            }
        }finally{socket=null;}
        List<Screen> devices=new ArrayList<>();
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(7);
        for(Map.Entry<InetAddress,URL> entry:locations.entrySet()){
            if(closed||System.nanoTime()>deadline||!DownloadTraffic.wifi(owner))break;
            try{
                Screen screen=parse(exchange(entry.getValue(),null,null),entry.getValue(),entry.getKey());
                if(screen!=null)devices.add(screen);
            }catch(Exception unsupported){}
        }
        return devices;
    }
    static String escape(String text){
        return text.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&apos;");
    }
    void send(Screen device,String method,String value)throws IOException{
        String arg;
        switch(method){
            case "SetAVTransportURI":arg="<CurrentURI>"+escape(value)+"</CurrentURI><CurrentURIMetaData></CurrentURIMetaData>";break;
            case "Seek":arg="<Unit>REL_TIME</Unit><Target>"+escape(value)+"</Target>";break;
            case "Play":arg="<Speed>1</Speed>";break;
            case "Pause":case "Stop":arg="";break;
            default:throw new IOException("Unsupported command");
        }
        String soap="<?xml version=\"1.0\" encoding=\"utf-8\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:"+method+" xmlns:u=\""+device.type+"\"><InstanceID>0</InstanceID>"+arg+"</u:"+method+"></s:Body></s:Envelope>";
        exchange(device.address,device.type+"#"+method,soap.getBytes(StandardCharsets.UTF_8));
    }
    private boolean valid(){return !closed&&!owner.isFinishing()&&!owner.isDestroyed();}
    interface Work{Runnable run()throws Exception;}
    private void execute(Work work){
        if(busy){Ui.toast(owner,"正在连接电视，请稍候");return;}
        if(!valid())return;
        if(!DownloadTraffic.wifi(owner)){Ui.toast(owner,"请先连接电视所在的 Wi-Fi");return;}
        busy=true;
        worker.submit(()->{
            try{
                Runnable done=work.run();
                owner.runOnUiThread(()->{busy=false;if(valid())done.run();});
            }catch(Exception e){
                owner.runOnUiThread(()->{busy=false;if(valid())Ui.toast(owner,"电视未响应，请检查网络和媒体格式");});
            }
        });
    }
    void open(Catalog.Item item,long position,Runnable accepted){
        if(chosenNetwork!=null&&!chosenNetwork.equals(currentNetwork()))active=null;
        if(active!=null){
            Screen tv=active;
            UiDialog.list(owner,tv.name,new String[]{"暂停电视播放","继续电视播放","停止投屏","将当前集投到此电视","选择其他电视"},-1,n->{
                if(n==3){confirm(tv,item,position,accepted);return;}
                if(n==4){scan(item,position,accepted);return;}
                execute(()->{send(tv,new String[]{"Pause","Play","Stop"}[n],"");
                    return ()->{if(n==2)active=null;Ui.toast(owner,n==2?"已停止投屏":"电视已接收指令");};});
            });
        }else scan(item,position,accepted);
    }
    private void scan(Catalog.Item item,long position,Runnable accepted){
        if(!DownloadTraffic.wifi(owner)){Ui.toast(owner,"请让设备与电视连接同一 Wi-Fi");return;}
        if(chosenNetwork!=null&&!chosenNetwork.equals(currentNetwork()))active=null;
        Ui.toast(owner,"正在查找同一 Wi-Fi 下的电视…");
        execute(()->{
            List<Screen> found=discover();
            return ()->{
                if(found.isEmpty()){UiDialog.message(owner,"没找到电视","请开启电视的 DLNA 媒体播放功能，确认两台设备连接同一 Wi-Fi，且路由器没有开启设备隔离。");return;}
                String[] names=new String[found.size()];
                for(int n=0;n<names.length;n++)names[n]=found.get(n).name+" · "+found.get(n).address.getHost();
                UiDialog.list(owner,"选择投屏电视",names,-1,n->confirm(found.get(n),item,position,accepted));
            };
        });
    }
    private void confirm(Screen tv,Catalog.Item item,long position,Runnable accepted){
        try{
            URL media=new URL(item.url);
            if(!Arrays.asList("http","https").contains(media.getProtocol())||media.getUserInfo()!=null)throw new IOException();
        }catch(Exception unsupported){Ui.toast(owner,"当前播放地址不支持直接投屏");return;}
        UiDialog.confirm(owner,"投到 "+tv.name+"？",tv.address.getHost()+"\n"+item.title+"\n电视将收到完整播放链接，可能包含临时令牌。仅在可信网络选择自己的电视。需要专用请求头的片源可能无法播放。","取消","确认投屏",()->execute(()->{
            send(tv,"SetAVTransportURI",item.url);send(tv,"Play","");
            if(position>=1000){
                long sec=position/1000;
                try{send(tv,"Seek",String.format(Locale.ROOT,"%02d:%02d:%02d",sec/3600,sec/60%60,sec%60));}
                catch(IOException unsupported){}
            }
            return ()->{active=tv;accepted.run();Ui.toast(owner,"电视已接收播放指令 · 在更多中控制投屏");};
        }));
    }
}
