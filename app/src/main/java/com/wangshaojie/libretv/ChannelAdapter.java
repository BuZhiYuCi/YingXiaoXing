package com.wangshaojie.libretv;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.*;
import java.util.*;
import org.json.JSONObject;

/** Live channel presentation. A single favorites index serves a full list refresh. */
final class ChannelAdapter extends BaseAdapter {
    /** Neutral text identifier while a remote logo loads, or when no logo exists. */
    static final class Mark extends Drawable {
        private static final java.util.regex.Pattern NUMBER=java.util.regex.Pattern.compile("[0-9+]+");
        String text;
        private float scale;
        private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        Mark(String name){
            ink.setTypeface(Typeface.DEFAULT_BOLD);
            ink.setTextAlign(Paint.Align.CENTER);
            bind(name);
        }
        void bind(String name){
            String shortName=name.startsWith("CCTV-")?name.substring(5):name.endsWith("卫视")?name.substring(0,name.length()-2):name;
            if(shortName.startsWith("CGTN"))shortName=shortName.length()>4?shortName.substring(4):"CGTN";
            text=shortName.substring(0,Math.min(shortName.length(),shortName.equals("CGTN")?4:3));
            scale=NUMBER.matcher(text).matches()?.45f:text.length()>2?.27f:.34f;
            ink.setColor(Ui.ACCENT_DEEP);
            invalidateSelf();
        }
        @Override public void draw(Canvas canvas){
            Rect r=getBounds();
            ink.setTextSize(r.height()*scale);
            canvas.drawText(text,r.exactCenterX(),r.exactCenterY()-(ink.ascent()+ink.descent())/2,ink);
        }
        @Override public void setAlpha(int alpha){ink.setAlpha(alpha);}
        @Override public void setColorFilter(ColorFilter filter){ink.setColorFilter(filter);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    private static void mark(ImageView icon,String title){
        Drawable old=icon.getDrawable();
        if(old instanceof Mark)((Mark)old).bind(title);
        else icon.setImageDrawable(new Mark(title));
    }
    private final Context context;
    private final Store store;
    private final List<Catalog.Item> shown;
    private final Set<String> favorites=new HashSet<>();
    private JSONObject channelHealth;
    private TvGuide guide;
    private String snapshot;

    ChannelAdapter(Context context,Store store,List<Catalog.Item> shown,JSONObject health,TvGuide guide){
        this.context=context;this.store=store;this.shown=shown;
        update(health,guide);
    }
    void update(JSONObject health,TvGuide programme){
        channelHealth=health;guide=programme;
        String raw=store.favoritesSnapshot();
        if(!raw.equals(snapshot)){
            favorites.clear();
            for(Catalog.Item item:store.items("favorites"))favorites.add(Store.itemKey(item));
            snapshot=raw;
        }
        notifyDataSetChanged();
    }
    private int d(int dp){return Ui.dp(context,dp);}
    public int getCount(){return shown.size();}public Object getItem(int p){return shown.get(p);}public long getItemId(int p){return p;}
    public View getView(int p,View old,android.view.ViewGroup parent){
        Catalog.Item item=shown.get(p);
        LinearLayout row;
        if(old instanceof LinearLayout)row=(LinearLayout)old;
        else{
            row=Ui.row(context);row.setBackground(Ui.focus());row.setPadding(d(14),d(12),d(16),d(12));
            ImageView symbol=new ImageView(context);symbol.setBackground(Ui.shape(Ui.ACCENT_SOFT,0,14));
            symbol.setScaleType(ImageView.ScaleType.CENTER);row.addView(symbol,new LinearLayout.LayoutParams(d(42),d(42)));
            LinearLayout body=Ui.column(context);
            TextView title=Ui.label(context,"",Ui.tv(context)?20:16,Ui.TEXT);
            title.setTypeface(null,android.graphics.Typeface.BOLD);body.addView(title);
            TextView sub=Ui.label(context,"",13,Ui.MUTED);sub.setPadding(0,d(4),0,0);body.addView(sub);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(d(12),0,d(8),0);
            row.addView(body,lp);
            ImageView play=new ImageView(context);play.setImageDrawable(new NavIcon("play",d(20),Ui.ACCENT_DEEP));row.addView(play);
        }
        ImageView icon=(ImageView)row.getChildAt(0);
        String logo=item.live?item.poster:"";
        if(item.live&&logo.isEmpty()&&guide!=null)logo=guide.logo(item);
        if(logo!=null&&!logo.isEmpty()){
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);Images.load(context,logo,icon);
            if(icon.getDrawable()==null||icon.getDrawable() instanceof Mark)mark(icon,item.title);
        }else{
            icon.setTag(null);icon.setScaleType(ImageView.ScaleType.CENTER);
            if(item.live)mark(icon,item.title);else icon.setImageDrawable(new NavIcon("list",d(22),Ui.ACCENT_DEEP));
        }
        LinearLayout body=(LinearLayout)row.getChildAt(1);
        ((TextView)body.getChildAt(0)).setText((favorites.contains(Store.itemKey(item))?"★ ":"")+item.title);
        JSONObject health=channelHealth.optJSONObject(item.url);
        String info=item.live?item.group:item.sourceName;
        if(health!=null)info+=(info.isEmpty()?"":"  ·  ")+(health.optBoolean("ok")?"可连接 "+health.optLong("millis")+" ms":"连接异常");
        if(item.live){
            if(!item.tvRoutes.isEmpty())info+="  ·  "+(item.tvRoutes.size()+1)+" 条线路";
            String programmes=guide==null?"":guide.info(item,System.currentTimeMillis());
            if(!programmes.isEmpty())info+="\n"+programmes;
        }
        TextView sub=(TextView)body.getChildAt(1);sub.setText(info);sub.setVisibility(info.isEmpty()?View.GONE:View.VISIBLE);
        return row;
    }
}
