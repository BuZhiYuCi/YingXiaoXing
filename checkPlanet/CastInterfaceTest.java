package com.wangshaojie.libretv;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=android.app.Application.class)
public class CastInterfaceTest {
    @Test public void screenDescription()throws Exception{
        InetAddress peer=InetAddress.getByName("192.168.50.123");
        URL loc=LivingRoom.location("HTTP/1.1 200 OK\r\nLOCATION: http://192.168.50.123:5050/desc.xml\r\n\r\n",peer);
        assertNotNull(loc);
        String xml="<root xmlns=\"urn:schemas-upnp-org:device-1-0\"><device><friendlyName>客厅电视</friendlyName>"+
            "<serviceList><service><serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>"+
            "<controlURL>/control</controlURL></service></serviceList></device></root>";
        LivingRoom.Screen d=LivingRoom.parse(xml,loc,peer);assertNotNull(d);
        assertEquals("客厅电视",d.name);assertEquals("http://192.168.50.123:5050/control",d.address.toString());
        assertNull(LivingRoom.parse(xml.replace(">/control<",">http://192.168.50.99/control<"),loc,peer));
        assertNull(LivingRoom.location("HTTP/1.1 200 OK\r\nLocation: http://192.168.50.1/tv\r\n",peer));
        assertNull(LivingRoom.parse("<!DOCTYPE root>"+xml,loc,peer));
    }
    @Test public void transportCommands()throws Exception{
        try(ServerSocket listener=new ServerSocket(0,6,InetAddress.getByName("127.0.0.1"))){
            List<String> messages=Collections.synchronizedList(new ArrayList<>());
            Thread server=new Thread(()->{
                for(int i=0;i<5;i++)try(Socket socket=listener.accept()){
                    BufferedReader r=new BufferedReader(new InputStreamReader(socket.getInputStream(),"UTF-8"));
                    int count=0;String line;
                    while((line=r.readLine())!=null&&!line.isEmpty())if(line.toLowerCase(Locale.ROOT).startsWith("content-length:"))count=Integer.parseInt(line.split(":")[1].trim());
                    char[] body=new char[count];
                    for(int n=0;n<count;){int got=r.read(body,n,count-n);if(got<0)break;n+=got;}
                    messages.add(new String(body));
                    socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 5\r\nConnection: close\r\n\r\n<ok/>".getBytes("UTF-8"));
                }catch(Exception e){return;}
            });server.setDaemon(true);server.start();
            LivingRoom cast=new LivingRoom(null);
            try{
                LivingRoom.Screen screen=new LivingRoom.Screen("Test",LivingRoom.TRANSPORT+"1",new URL("http://127.0.0.1:"+listener.getLocalPort()+"/transport"));
                cast.send(screen,"SetAVTransportURI","https://example.org/test.mp4?a=b&c=2");
                cast.send(screen,"Play","");cast.send(screen,"Seek","00:02:12");cast.send(screen,"Pause","");cast.send(screen,"Stop","");
                assertEquals(5,messages.size());
                assertTrue(messages.get(0).contains("a=b&amp;c=2"));assertTrue(messages.get(1).contains("<Speed>1</Speed>"));
                assertTrue(messages.get(2).contains("<Target>00:02:12</Target>"));assertTrue(messages.get(3).contains("u:Pause"));
                assertTrue(messages.get(4).contains("u:Stop"));
            }finally{cast.close();}
        }
    }
}
