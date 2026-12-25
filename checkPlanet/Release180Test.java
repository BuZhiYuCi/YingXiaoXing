package com.wangshaojie.libretv;

import android.content.*;
import android.widget.*;
import android.view.View;
import java.io.*;
import java.util.*;
import org.json.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=android.app.Application.class)
public class Release180Test {
    @Test public void noMessageOrCauseInCrash()throws Exception{
        Context context=RuntimeEnvironment.getApplication();
        Throwable ex=new IOException("https://example.org/?token=private-value",new IllegalArgumentException("secret-detail"));
        String summary=LibreTvApplication.diagnostic(ex);
        assertTrue(summary.contains("IOException"));assertTrue(summary.contains("IllegalArgumentException"));
        assertFalse(summary.contains("private-value"));assertFalse(summary.contains("secret-detail"));
        try(FileWriter w=new FileWriter(new File(context.getFilesDir(),"crash.log"))){w.write("legacy sensitive message");}
        assertEquals("",LibreTvApplication.pendingCrash(context));
        assertFalse(Net.brief(ex).contains("private-value"));
    }
    @Test public void refreshChannelFavoriteWithoutRecreatingList(){
        Context c=RuntimeEnvironment.getApplication();Store s=new Store(c);Ui.palette(c,new JSONObject());
        Catalog.Item it=new Catalog.Item();it.live=true;it.url="https://example.org/a";it.title="示例";
        ChannelAdapter a=new ChannelAdapter(c,s,Collections.singletonList(it),new JSONObject(),null);
        ListView parent=new ListView(c);InterfaceTest find=new InterfaceTest();
        View row=a.getView(0,null,parent);assertNotNull(find.find(row,"示例"));
        s.toggleFavorite(it);a.update(new JSONObject(),null);
        assertNotNull(find.find(a.getView(0,row,parent),"★ 示例"));
        s.toggleFavorite(it);a.update(new JSONObject(),null);
        assertNotNull(find.find(a.getView(0,row,parent),"示例"));
    }
}
