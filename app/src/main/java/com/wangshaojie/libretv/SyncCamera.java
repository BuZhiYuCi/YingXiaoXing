package com.wangshaojie.libretv;

import android.graphics.*;
import android.hardware.Camera;
import android.view.TextureView;
import com.google.zxing.*;
import com.google.zxing.common.*;
import com.google.zxing.qrcode.*;

@SuppressWarnings("deprecation")
final class SyncCamera extends TextureView implements TextureView.SurfaceTextureListener {
    private final SyncActivity host;
    private Camera camera;
    private volatile boolean closed;
    SyncCamera(SyncActivity host){
        super(host);this.host=host;setSurfaceTextureListener(this);
    }
    static Bitmap drawCode(String code)throws Exception{
        BitMatrix m=new QRCodeWriter().encode(code,BarcodeFormat.QR_CODE,640,640);
        int[] pixels=new int[640*640];
        for(int y=0;y<640;y++)for(int x=0;x<640;x++)pixels[y*640+x]=m.get(x,y)?Color.BLACK:Color.WHITE;
        return Bitmap.createBitmap(pixels,640,640,Bitmap.Config.ARGB_8888);
    }
    static String decode(LuminanceSource src)throws Exception{
        return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(src))).getText();
    }
    public void onSurfaceTextureAvailable(SurfaceTexture surface,int w,int h){
        if(closed)return;
        try{
            Camera.CameraInfo info=new Camera.CameraInfo();
            int id=0;
            for(int i=0;i<Camera.getNumberOfCameras();i++){
                Camera.getCameraInfo(i,info);
                if(info.facing==Camera.CameraInfo.CAMERA_FACING_BACK){id=i;break;}
            }
            Camera.getCameraInfo(id,info);
            camera=Camera.open(id);
            Camera.Parameters p=camera.getParameters();
            p.setPreviewFormat(ImageFormat.NV21);
            if(p.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            Camera.Size best=null;
            for(Camera.Size size:p.getSupportedPreviewSizes())
                if(best==null||Math.abs(size.width-1280)<Math.abs(best.width-1280))best=size;
            p.setPreviewSize(best.width,best.height);camera.setParameters(p);
            int rotation=host.getWindowManager().getDefaultDisplay().getRotation()*90;
            int angle=info.facing==Camera.CameraInfo.CAMERA_FACING_FRONT?
                (360-(info.orientation+rotation)%360)%360:(info.orientation-rotation+360)%360;
            camera.setDisplayOrientation(angle);
            float ratio=angle%180==0?(float)best.width/best.height:(float)best.height/best.width;
            Matrix matrix=new Matrix();matrix.setScale(Math.max(1,ratio*h/w),Math.max(1,w/(ratio*h)),w/2f,h/2f);
            setTransform(matrix);
            camera.setPreviewTexture(surface);camera.startPreview();next();
        }catch(Exception e){close();host.cameraError();}
    }
    private void next(){
        if(closed)return;
        try{
            camera.setOneShotPreviewCallback((data,c)->{
                if(closed)return;
                Camera.Size s=c.getParameters().getPreviewSize();
                new Thread(()->{
                    try{
                        String qr=decode(new PlanarYUVLuminanceSource(data,s.width,s.height,0,0,s.width,s.height,false));
                        host.runOnUiThread(()->{if(!closed){close();host.scanned(qr);}});
                    }catch(Exception e){postDelayed(this::next,150);}
                },"vp-qr").start();
            });
        }catch(RuntimeException e){close();host.cameraError();}
    }
    void close(){
        closed=true;
        if(camera!=null){camera.release();camera=null;}
    }
    public boolean onSurfaceTextureDestroyed(SurfaceTexture s){close();return true;}
    public void onSurfaceTextureSizeChanged(SurfaceTexture s,int w,int h){}
    public void onSurfaceTextureUpdated(SurfaceTexture s){}
}
