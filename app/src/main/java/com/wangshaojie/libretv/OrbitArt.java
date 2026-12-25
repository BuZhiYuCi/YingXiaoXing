package com.wangshaojie.libretv;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.content.res.Resources;
import java.util.concurrent.Executor;

/** One local sky per activity; the planet stays below the controls on content pages. */
final class OrbitArt extends Drawable {
    private final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG|Paint.ANTI_ALIAS_FLAG);
    private final boolean dark=Ui.night;
    private final int base=Ui.BG;
    private final float density;
    private final Rect target=new Rect();
    private final Paint fade=new Paint();
    private boolean profile;
    private volatile Bitmap sky;
    private final android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());
    OrbitArt(Resources res,Executor worker){
        density=res.getDisplayMetrics().density;
        worker.execute(()->{
            BitmapFactory.Options options=new BitmapFactory.Options();
            options.inSampleSize=res.getDisplayMetrics().widthPixels<=440?2:1;
            sky=BitmapFactory.decodeResource(res,dark?R.drawable.orbit_night:R.drawable.orbit_day,options);
            main.post(this::invalidateSelf);
        });
    }
    boolean ready(){return sky!=null;}
    void profile(boolean show){profile=show;invalidateSelf();}
    @Override protected void onBoundsChange(Rect b){
        int w=b.width(),h=b.height();
        if(w<1||h<1)return;
        int top=dark?0x98040a1e:0xaaf4f9ff;
        fade.setShader(new LinearGradient(0,0,0,Math.min(h,310*density),
            top,base,Shader.TileMode.CLAMP));
        target.set(0,0,w,h);
    }
    @Override public void draw(Canvas c){
        Bitmap b=sky;
        c.drawColor(base);
        if(b==null)return;
        c.drawBitmap(b,null,target,paint);
        if(!profile)c.drawRect(target,fade);
    }
    public void setAlpha(int alpha){paint.setAlpha(alpha);}
    public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);}
    public int getOpacity(){return PixelFormat.OPAQUE;}

    /** Thin orbital paths around the mascot, no banner or tile. */
    static final class Badge extends Drawable {
        private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Drawable mascot;
        private final boolean dark=Ui.night;
        Badge(Drawable mascot){this.mascot=mascot;}
        @Override public void draw(Canvas c){
            Rect r=getBounds();float u=Math.min(r.width()/184f,r.height()/108f);
            c.save();c.translate(r.exactCenterX(),r.exactCenterY());c.scale(u,u);
            pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(1);
            pen.setColor(dark?0x805decff:0x886489ff);
            c.drawCircle(0,0,47,pen);
            c.save();c.rotate(-16);
            pen.setColor(dark?0xaa959cff:0xbbffffff);
            c.drawOval(-85,-17,85,17,pen);
            pen.setColor(dark?0xff62faff:0xff3255e3);pen.setStyle(Paint.Style.FILL);
            c.drawCircle(-72,9,3,pen);c.drawCircle(82,-4,2,pen);c.restore();
            mascot.setBounds(-44,-44,44,44);mascot.draw(c);
            c.restore();
        }
        public void setAlpha(int a){pen.setAlpha(a);}
        public void setColorFilter(ColorFilter f){pen.setColorFilter(f);}
        public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
