package com.wangshaojie.libretv;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.*;
import java.util.*;
import javax.net.ssl.*;
import org.json.JSONObject;

final class Pairing implements Closeable {
    static final int MAX=1024*1024;
    static final SecureRandom random=new SecureRandom();
    final String token,pin;
    final InetSocketAddress endpoint;
    private volatile ServerSocket listener;
    private volatile Socket channel;
    private volatile boolean closed;
    private DataInputStream in;
    private DataOutputStream out;

    static String hex(byte[] bytes){
        StringBuilder b=new StringBuilder();
        for(byte v:bytes)b.append(Character.forDigit((v>>4)&15,16)).append(Character.forDigit(v&15,16));
        return b.toString();
    }
    static String hash(String s)throws Exception{
        return hex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
    }
    static String fingerprint(X509Certificate c)throws GeneralSecurityException{
        return hex(MessageDigest.getInstance("SHA-256").digest(c.getEncoded()));
    }
    Pairing(InetSocketAddress addr,String pin,String token){
        endpoint=addr;this.pin=pin;this.token=token;
    }
    String qr(){
        return "VP1|"+endpoint.getAddress().getHostAddress()+"|"+endpoint.getPort()+"|"+pin+"|"+token;
    }
    static Pairing parse(String qr,InetAddress own,int prefix)throws Exception{
        String[] fields=qr.split("\\|",-1);
        if(fields.length!=5||!"VP1".equals(fields[0])||!fields[1].matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")
            ||!fields[2].matches("[0-9]{4,5}")||!fields[3].matches("[0-9a-f]{64}")||!fields[4].matches("[0-9a-f]{32}"))
            throw new IOException();
        byte[] ip=new byte[4];
        String[] parts=fields[1].split("\\.");
        for(int i=0;i<4;i++){
            int octet=Integer.parseInt(parts[i]);
            if(octet>255)throw new IOException();
            ip[i]=(byte)octet;
        }
        InetAddress peer=InetAddress.getByAddress(ip);
        int port=Integer.parseInt(fields[2]);
        if(port<1024||port>65535||!sameLan(own,peer,prefix))throw new IOException();
        return new Pairing(new InetSocketAddress(peer,port),fields[3],fields[4]);
    }
    static boolean sameLan(InetAddress a,InetAddress b,int prefix){
        if(!(a instanceof Inet4Address)||!(b instanceof Inet4Address)||!a.isSiteLocalAddress()
            ||!b.isSiteLocalAddress()||a.equals(b)||prefix<8||prefix>31)return false;
        byte[] x=a.getAddress(),y=b.getAddress();
        for(int i=0;i<prefix;i++)if(((x[i/8]^y[i/8])&(128>>(i%8)))!=0)return false;
        return true;
    }
    static Pairing listen(InetAddress addr, PrivateKey identity,
                          X509Certificate cert)throws Exception{
        X509KeyManager manager=new X509KeyManager(){
            public String chooseServerAlias(String type,Principal[] issuers,Socket socket){return "EC".equals(type)?"vp":null;}
            public String[] getServerAliases(String type,Principal[] issuers){return "EC".equals(type)?new String[]{"vp"}:null;}
            public String chooseClientAlias(String[] t,Principal[] i,Socket s){return null;}
            public String[] getClientAliases(String t,Principal[] i){return null;}
            public X509Certificate[] getCertificateChain(String alias){return new X509Certificate[]{cert};}
            public PrivateKey getPrivateKey(String alias){return identity;}
        };
        SSLContext ctx=SSLContext.getInstance("TLS");
        ctx.init(new KeyManager[]{manager},null,random);
        byte[] bytes=new byte[16];random.nextBytes(bytes);
        String pin=fingerprint(cert);
        SSLServerSocket server=(SSLServerSocket)ctx.getServerSocketFactory().createServerSocket(0,1,addr);
        server.setSoTimeout(120000);
        Pairing pair=new Pairing(new InetSocketAddress(addr,server.getLocalPort()),pin,hex(bytes));
        pair.listener=server;return pair;
    }
    private void streams(SSLSocket s)throws Exception{
        channel=s;
        if(closed){s.close();throw new IOException();}
        s.setEnabledProtocols(new String[]{"TLSv1.2"});
        s.setSoTimeout(10000);s.startHandshake();
        in=new DataInputStream(s.getInputStream());out=new DataOutputStream(s.getOutputStream());
    }
    String accept(int prefix)throws Exception{
        SSLSocket socket=(SSLSocket)listener.accept();
        listener.close();
        if(!endpoint.getAddress().isLoopbackAddress()&&!sameLan(endpoint.getAddress(),socket.getInetAddress(),prefix)){socket.close();throw new IOException();}
        streams(socket);
        if(!MessageDigest.isEqual(token.getBytes(StandardCharsets.US_ASCII),read(32)))throw new IOException();
        String code=String.format(Locale.ROOT,"%06d",random.nextInt(1000000));
        write(code);channel.setSoTimeout(120000);return code;
    }
    String connect(InetAddress own)throws Exception{
        X509TrustManager trust=new X509TrustManager(){
            public void checkClientTrusted(X509Certificate[] chain,String type)throws CertificateException{throw new CertificateException();}
            public void checkServerTrusted(X509Certificate[] chain,String type)throws CertificateException{
                if(chain==null||chain.length==0)throw new CertificateException();
                chain[0].checkValidity();
                try{
                    if(!pin.equals(fingerprint(chain[0])))throw new CertificateException();
                }catch(GeneralSecurityException ex){throw new CertificateException(ex);}
            }
            public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
        };
        SSLContext ctx=SSLContext.getInstance("TLS");ctx.init(null,new TrustManager[]{trust},random);
        SSLSocket socket=(SSLSocket)ctx.getSocketFactory().createSocket();
        channel=socket;
        if(closed){socket.close();throw new IOException();}
        socket.bind(new InetSocketAddress(own,0));socket.connect(endpoint,8000);
        streams(socket);write(token);
        String code=new String(read(6),StandardCharsets.US_ASCII);
        if(!code.matches("[0-9]{6}"))throw new IOException();
        socket.setSoTimeout(120000);return code;
    }
    void write(String message)throws IOException{
        byte[] bytes=message.getBytes(StandardCharsets.UTF_8);
        if(bytes.length>MAX)throw new IOException();
        out.writeInt(bytes.length);out.write(bytes);out.flush();
    }
    byte[] read(int max)throws IOException{
        int n=in.readInt();if(n<=0||n>max)throw new IOException();
        byte[] buf=new byte[n];in.readFully(buf);return buf;
    }
    void expect(String value)throws IOException{
        if(!value.equals(new String(read(16),StandardCharsets.UTF_8)))throw new IOException();
    }
    JSONObject receive()throws Exception{
        write("ready");return new JSONObject(new String(read(MAX),StandardCharsets.UTF_8));
    }
    public void close(){
        closed=true;
        try{if(listener!=null)listener.close();}catch(IOException ignored){}
        try{if(channel!=null)channel.close();}catch(IOException ignored){}
    }
}
