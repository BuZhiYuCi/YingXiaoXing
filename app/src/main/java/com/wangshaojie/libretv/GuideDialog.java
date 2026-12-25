package com.wangshaojie.libretv;

import android.app.Activity;
import android.widget.*;
import org.json.JSONObject;

final class GuideDialog {
    private GuideDialog(){}
    static void show(Activity host,Store store,Runnable saved){
        LinearLayout card=Ui.column(host);
        EditText field=Ui.input(host,"https://…/guide.xml");
        field.setText(store.object("tvGuide").optString("address"));
        card.addView(Ui.label(host,"填写有权使用的 XMLTV 地址。本版本不预填节目单。支持 XML 和 XML.GZ，解压后上限 12 MiB。",14,Ui.MUTED));
        card.addView(Ui.gap(host,12));
        card.addView(Ui.gap(host,10));card.addView(field);
        card.addView(Ui.link(host,"清空地址 · 保存后关闭",()->field.setText("")));
        card.addView(Ui.label(host,"保存后设备直接访问所填地址。节目时间按设备时区显示。",13,Ui.MUTED));
        UiDialog.form(host,"电视节目单",card,"取消","保存并刷新",()->{
            String url=field.getText().toString().trim();
            if(!url.isEmpty()&&Catalog.httpUrl(url,null)==null){field.setError("请输入 HTTP 或 HTTPS 地址");return false;}
            try{store.putObject("tvGuide",new JSONObject().put("address",url));}catch(Exception e){return false;}
            saved.run();return true;
        });
    }
}
