package com.wangshaojie.libretv;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import org.robolectric.*;
import org.robolectric.annotation.*;
import android.graphics.Bitmap;
import com.google.zxing.RGBLuminanceSource;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=android.app.Application.class,qualifiers="zh-rCN-w390dp-h844dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SyncInterfaceTest {
    @Test public void pageAndQr()throws Exception{
        SyncActivity a=Robolectric.buildActivity(SyncActivity.class).setup().get();
        RenderTest.snap(a.findViewById(android.R.id.content),"sync");
        String q="VP1|192.168.0.11|14567|"+Pairing.hash("example")+"|"+Pairing.hash("test").substring(0,32);
        Bitmap b=SyncCamera.drawCode(q);
        int[] pixels=new int[640*640];b.getPixels(pixels,0,640,0,0,640,640);
        assertEquals(q,SyncCamera.decode(new RGBLuminanceSource(640,640,pixels)));
    }
}
