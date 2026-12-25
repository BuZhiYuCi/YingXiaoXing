package com.wangshaojie.libretv;

import android.app.Activity;
import android.os.*;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.*;
import android.security.keystore.*;
import android.view.*;
import android.widget.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public final class SyncActivity extends Activity {
    private Store store;
    private LinearLayout body;
    private SyncCamera camera;
    private Session active;
    private boolean foreground;
    private final Handler handler=new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        store=new Store(this);Ui.palette(this,store.object("preferences"));home();
    }
    private void page(String title,String hint){
        LinearLayout root=Ui.column(this);Ui.inset(this,root);
        root.addView(Ui.topBar(this,"局域网同步",this::finish,null));
        body=Ui.column(this);Ui.padding(body,18);
        body.addView(Ui.heading(this,title));note(hint);
        root.addView(Ui.scroll(this,body),new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);
    }
    private void note(String text){
        gap();TextView t=Ui.label(this,text,14,Ui.MUTED);t.setLineSpacing(0,1.25f);body.addView(t);gap();
    }
    private void gap(){body.addView(Ui.gap(this,10));}
    private CheckBox option(LinearLayout parent,String name,boolean checked){
        CheckBox b=new CheckBox(this);b.setText(name);b.setTextColor(Ui.TEXT);b.setTextSize(15);
        b.setMinHeight(Ui.dp(this,46));b.setChecked(checked);b.setButtonTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        parent.addView(b);return b;
    }
    private void home(){
        page("手机与平板接续观看","同一 Wi-Fi 下单次同步，不上传云端。");
        if(Build.VERSION.SDK_INT<23){note("同步需要 Android 6.0 或更高版本。");return;}
        body.addView(Ui.primary(this,"扫码接收",this::scan),-1,-2);gap();
        LinearLayout card=Ui.panel(this);body.addView(card);card.addView(Ui.heading(this,"从本机发送"));
        CheckBox fav=option(card,"我的收藏",true),history=option(card,"观看进度",true),prefs=option(card,"外观与播放偏好",false);
        JSONArray sources=store.array("sources");
        LinearLayout list=Ui.column(this);
        Map<CheckBox,JSONObject> options=new LinkedHashMap<>();
        for(int i=0;i<sources.length();i++){
            JSONObject s=sources.optJSONObject(i);
            if(SyncData.eligible(s))options.put(option(list,s.optString("name")+"\n"+s.optString("url"),false),s);
        }
        CheckBox expand=option(card,"选择片源  ·  默认不发送",false);
        card.addView(list);list.setVisibility(View.GONE);
        list.addView(Ui.label(this,"仅勾选不含口令或私有路径的公开地址。接收后默认停用。",13,Ui.MUTED));
        expand.setOnCheckedChangeListener((v,on)->list.setVisibility(on?View.VISIBLE:View.GONE));
        card.addView(Ui.gap(this,12));
        card.addView(Ui.soft(this,"预览并生成配对码",()->{
            try{
                List<JSONObject> picked=new ArrayList<>();
                if(expand.isChecked())for(CheckBox b:options.keySet())if(b.isChecked())picked.add(options.get(b));
                JSONObject data=SyncData.send(store,fav.isChecked(),history.isChecked(),prefs.isChecked(),picked);
                if(SyncData.size(data,"favorites")+SyncData.size(data,"history")+picked.size()==0&&
                    (!prefs.isChecked()||data.getJSONObject("preferences").length()==0)){Ui.message(this,"没有可发送的记录，请检查选择。");return;}
                if(data.toString().getBytes("UTF-8").length>Pairing.MAX){Ui.message(this,"内容超过 1 MB，请按类别分批同步。");return;}
                UiDialog.confirm(this,"确认发送范围",SyncData.counts(data)+"\n已排除 "+data.optInt("skipped")+
                    " 条不支持的记录。收藏和进度可能包含播放路径，请仅与可信设备配对。","返回","生成配对码",()->start(data,null));
            }catch(Exception e){Ui.message(this,"无法准备数据，请检查所选内容。");}
        }),-1,-2);
        note("不传离线视频、搜索记录和请求头。直播记录、带查询参数或身份信息的地址会跳过。仅有片源编号的收藏需两端有同一片源。");
    }
    private void scan(){
        if(Build.VERSION.SDK_INT<23)return;
        if(checkSelfPermission(android.Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{android.Manifest.permission.CAMERA},86);return;
        }
        page("扫描发送端的二维码","将二维码完整放入画面。相机画面只在本机识别。");
        camera=new SyncCamera(this);body.addView(camera,-1,Ui.dp(this,300));cancelButton();
    }
    @Override public void onRequestPermissionsResult(int request,String[] p,int[] results){
        super.onRequestPermissionsResult(request,p,results);
        if(request==86&&results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)scan();
        else cameraError();
    }
    void cameraError(){stop();home();Ui.message(this,"扫码需要相机权限和可用的摄像头，请检查系统权限后重试。");}
    void scanned(String code){camera=null;start(null,code);}
    private void cancelButton(){gap();body.addView(Ui.soft(this,"取消同步",()->{stop();home();}));}
    private void start(JSONObject data,String code){
        if(active!=null||!foreground)return;
        page("正在建立连接","请保持两台设备在此页面。");cancelButton();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        active=new Session(data,code);active.arm();active.start();
    }
    private void stop(){
        if(camera!=null){camera.close();camera=null;}
        Session s=active;active=null;
        if(s!=null){handler.removeCallbacks(s.timeout);s.interrupt();if(s.pair!=null)new Thread(s.pair::close).start();}
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    @Override protected void onStart(){super.onStart();foreground=true;}
    @Override protected void onStop(){
        foreground=false;
        if(active!=null||camera!=null){stop();if(!isFinishing())home();}
        super.onStop();
    }
    private LinkAddress wifi()throws Exception{
        ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
        for(Network n:cm.getAllNetworks()){
            NetworkCapabilities c=cm.getNetworkCapabilities(n);LinkProperties l=cm.getLinkProperties(n);
            if(c!=null&&c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&l!=null)
                for(LinkAddress a:l.getLinkAddresses())if(a.getAddress() instanceof java.net.Inet4Address&&a.getAddress().isSiteLocalAddress())return a;
        }
        throw new java.net.UnknownHostException();
    }
    private final class Session extends Thread {
        final JSONObject data;
        final String qr;
        final BlockingQueue<Boolean> approvals=new ArrayBlockingQueue<>(1);
        volatile Pairing pair;
        final Runnable timeout=()->{if(active==this)end("同步超时","连接已关闭，请重新配对。");};
        String alias;
        KeyStore keys;
        Session(JSONObject data,String code){super("vp-sync");this.data=data;qr=code;}
        void arm(){handler.removeCallbacks(timeout);handler.postDelayed(timeout,120000);}
        void ui(Runnable action){runOnUiThread(()->{if(active==this&&foreground&&!isFinishing())action.run();});}
        void end(String title,String text){
            stop();page(title,text);body.addView(Ui.primary(SyncActivity.this,"完成",SyncActivity.this::finish));
            gap();body.addView(Ui.soft(SyncActivity.this,"重新选择",SyncActivity.this::home));
        }
        void approve(String title,String hint,String button){
            arm();page(title,hint);
            body.addView(Ui.primary(SyncActivity.this,button,()->{
                page(title,"已核对，请等待另一台设备完成操作。");cancelButton();approvals.offer(true);
            }));cancelButton();
        }
        @android.annotation.TargetApi(23)
        void serve(LinkAddress addr)throws Exception{
            keys=KeyStore.getInstance("AndroidKeyStore");keys.load(null);
            alias="vp-session-"+UUID.randomUUID();
            KeyPairGenerator gen=KeyPairGenerator.getInstance("EC","AndroidKeyStore");
            gen.initialize(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY)
                .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_NONE,KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA384,KeyProperties.DIGEST_SHA512)
                .setCertificateNotBefore(new Date(System.currentTimeMillis()-86400000L))
                .setCertificateNotAfter(new Date(System.currentTimeMillis()+86400000L)).build());
            PrivateKey key=gen.generateKeyPair().getPrivate();
            pair=Pairing.listen(addr.getAddress(),key,(X509Certificate)keys.getCertificate(alias));
            if(isInterrupted())return;
            Bitmap code=SyncCamera.drawCode(pair.qr());
            ui(()->{
                arm();page("用另一台设备扫码","打开「设置 → 局域网同步 → 扫码接收」。二维码两分钟内有效，仅限一台设备。");
                ImageView picture=new ImageView(SyncActivity.this);picture.setImageBitmap(code);
                body.addView(picture,-1,Ui.dp(SyncActivity.this,262));note(SyncData.counts(data));cancelButton();
            });
            String pin=pair.accept(addr.getPrefixLength());
            ui(()->approve("核对码  "+pin,"仅当对方也显示相同数字时发送。\n"+SyncData.counts(data),"一致，发送"));
            approvals.take();pair.expect("ready");pair.write(data.toString());
            pair.expect("saved");ui(()->end("对方已确认合并","未改动本机数据。接收端可查看实际合并数量。"));
        }
        void joinPeer(LinkAddress addr)throws Exception{
            pair=Pairing.parse(qr,addr.getAddress(),addr.getPrefixLength());
            if(isInterrupted())return;
            String pin=pair.connect(addr.getAddress());
            ui(()->approve("核对码  "+pin,"与发送端数字一致后，先接收预览，不会立即写入。","一致，查看预览"));
            approvals.take();
            JSONObject incoming=pair.receive();
            ui(()->{
                try{
                    SyncData preview=SyncData.merge(store,incoming,false);
                    arm();page("确认合并",preview.summary()+"\n\n重复收藏保留本机，同集按观看时间取较新记录。无痕模式不导入进度，历史满 60 条时不新增。仅覆盖所传偏好，新片源默认停用。"+preview.details);
                    body.addView(Ui.primary(SyncActivity.this,"确认写入本机",()->{
                        try{
                            SyncData result=SyncData.merge(store,incoming,true);
                            setResult(RESULT_OK);Ui.palette(SyncActivity.this,store.object("preferences"));
                            page("已合并到本机",result.summary());approvals.offer(true);
                        }catch(Exception e){end("合并失败","请检查数据后重试。");}
                    }));cancelButton();
                }catch(Exception e){end("无法读取同步内容","未写入本机。");}
            });
            approvals.take();
            try{pair.write("saved");}catch(Exception ignored){}
            ui(()->{stop();body.addView(Ui.primary(SyncActivity.this,"完成",SyncActivity.this::finish));});
        }
        @Override public void run(){
            try{
                LinkAddress addr=wifi();
                if(addr.getPrefixLength()<8||addr.getPrefixLength()>31)throw new java.net.UnknownHostException();
                if(data!=null)serve(addr);else joinPeer(addr);
            }catch(java.net.UnknownHostException e){ui(()->end("请连接 Wi-Fi","两台设备需要连接同一支持 IPv4 的无线网络。"));}
            catch(Exception e){ui(()->end("未收到完成确认","请检查二维码、两端时间和 Wi-Fi 是否允许设备互访。对方取消或配对过期也会断开连接。"));}
            finally{
                if(pair!=null)pair.close();
                if(alias!=null)try{keys.deleteEntry(alias);}catch(Exception ignored){}
            }
        }
    }
}
