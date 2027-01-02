package jp.jm23.panel;

import android.graphics.*;

/** Each screen has its own sprite revisions and reusable nearest-neighbour bitmap. */
public final class CanvasInk implements Instruments.Ink {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pixel=new Paint();
    private final RectF target=new RectF();
    private final Typeface plain=Typeface.create("sans-serif",Typeface.BOLD);
    private final Typeface slant=Typeface.create("sans-serif",Typeface.BOLD_ITALIC);
    private final Instruments panel=new Instruments(this);
    public void setJapanese(boolean value){panel.setJapanese(value);}
    private static final class Sprite {
        Bitmap bitmap;
        int stamp=-1;
    }
    private final Sprite driving=new Sprite(), tilted=new Sprite();
    private Sprite sprite;
    private Canvas c;

    public void draw(Canvas canvas,int w,int h,Instruments.Drive data,Instruments.Attitude attitude) {
        if(w<=0 || h<=0) return;
        c=canvas;
        c.save();
        c.clipRect(0,0,w,h);
        c.drawColor(Color.BLACK);
        float scale=Math.min(w/1200f,h/490f);
        c.translate((w-1200*scale)/2,(h-490*scale)/2);
        c.scale(scale,scale);
        sprite=attitude==null?driving:tilted;
        if(attitude==null) panel.drive(data); else panel.tilt(attitude);
        c.restore();
        c=null;
    }
    public void line(float x,float y,float x2,float y2,float width,int color) {
        p.setColor(color);p.setStrokeWidth(width);
        c.drawLine(x,y,x2,y2,p);
    }
    public void text(String s,float x,float mid,float size,int color,boolean italic) {
        p.setTextSize(size);p.setTypeface(italic?slant:plain);
        p.setColor(color);p.setTextAlign(Paint.Align.CENTER);
        c.drawText(s,x,mid-(p.ascent()+p.descent())/2,p);
    }
    public void sprite(int[] colors,int revision,int side,float cx,float cy,float size) {
        if(sprite.bitmap==null) {
            sprite.bitmap=Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888);
            pixel.setFilterBitmap(false);
        }
        if(sprite.stamp!=revision) {
            sprite.bitmap.setPixels(colors,0,side,0,0,side,side);
            sprite.stamp=revision;
        }
        target.set(cx-size/2,cy-size/2,cx+size/2,cy+size/2);
        c.drawBitmap(sprite.bitmap,null,target,pixel);
    }
}
