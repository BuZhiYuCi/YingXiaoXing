package com.wangshaojie.libretv;

import java.net.*;
import java.io.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import static org.junit.Assert.*;

public class PairingTest {
    static PrivateKey key;
    static X509Certificate cert;
    static InetAddress addr;
    @BeforeClass public static void ephemeral()throws Exception{
        addr=InetAddress.getLoopbackAddress();
        Path folder=Files.createTempDirectory("vp-test"),file=folder.resolve("pair.p12");
        String password=UUID.randomUUID().toString();
        try{
            ProcessBuilder b=new ProcessBuilder(System.getProperty("java.home")+"/bin/keytool","-genkeypair","-alias","vp",
                "-storetype","PKCS12","-keystore",file.toString(),"-storepass:env","VP_TEST","-keyalg","EC","-groupname","secp256r1","-dname","CN=localhost");
            b.environment().put("VP_TEST",password);assertEquals(0,b.start().waitFor());
            KeyStore ks=KeyStore.getInstance("PKCS12");
            try(InputStream in=Files.newInputStream(file)){ks.load(in,password.toCharArray());}
            key=(PrivateKey)ks.getKey("vp",password.toCharArray());cert=(X509Certificate)ks.getCertificate("vp");
        }finally{Files.deleteIfExists(file);Files.deleteIfExists(folder);}
    }
    @Test public void privateSubnetOnly()throws Exception{
        InetAddress own=InetAddress.getByName("192.168.1.2");
        String q="VP1|192.168.1.3|23456|"+Pairing.hash("fixture")+"|"+Pairing.hash("x").substring(0,32);
        assertEquals(q,Pairing.parse(q,own,24).qr());
        for(String bad:new String[]{"192.168.1.2","192.168.2.3","10.0.0.1","127.0.0.1","example.org","8.8.8.8"})
            assertThrows(Exception.class,()->Pairing.parse(q.replace("192.168.1.3",bad),own,24));
    }
    @Test(timeout=20000) public void transfer()throws Exception{
        try(Pairing server=Pairing.listen(addr,key,cert);Pairing client=new Pairing(server.endpoint,server.pin,server.token)){
            FutureTask<String> task=new FutureTask<>(()->{
                String code=server.accept(0);server.expect("ready");server.write("{\"version\":1}");server.expect("saved");return code;
            });
            new Thread(task).start();
            String code;try{code=client.connect(addr);}catch(Exception ex){client.close();task.get();throw ex;}assertEquals(1,client.receive().getInt("version"));client.write("saved");
            assertEquals(code,task.get());assertThrows(IOException.class,()->client.write("a".repeat(Pairing.MAX+1)));
        }
    }
    @Test(timeout=30000) public void rejectWrongPinOrToken()throws Exception{
        for(boolean wrongPin:new boolean[]{true,false}){
            try(Pairing server=Pairing.listen(addr,key,cert);Pairing client=new Pairing(server.endpoint,
                wrongPin?Pairing.hash("other"):server.pin,wrongPin?server.token:"0".repeat(32))){
                FutureTask<Boolean> task=new FutureTask<>(()->{
                    try{server.accept(0);return false;}catch(IOException e){return true;}finally{server.close();}
                });
                new Thread(task).start();assertThrows(IOException.class,()->client.connect(addr));assertTrue(task.get());
            }
        }
    }
}
