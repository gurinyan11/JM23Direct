package jp.jm23.panel;

import android.graphics.*;

/** One reusable bitmap per view, with nearest-neighbour scaling for the sprite. */
public final class CanvasInk implements Instruments.Ink {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pixel=new Paint();
    private final RectF target=new RectF();
    private final Typeface plain=Typeface.create("sans-serif",Typeface.BOLD);
    private final Typeface slant=Typeface.create("sans-serif",Typeface.BOLD_ITALIC);
    private final Instruments panel=new Instruments(this);
    public void setJapanese(boolean value){panel.setJapanese(value);}
    private Bitmap sprite;
    private int stamp=-1;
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
        if(sprite==null) {
            sprite=Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888);
            pixel.setFilterBitmap(false);
        }
        if(stamp!=revision) {
            sprite.setPixels(colors,0,side,0,0,side,side);
            stamp=revision;
        }
        target.set(cx-size/2,cy-size/2,cx+size/2,cy+size/2);
        c.drawBitmap(sprite,null,target,pixel);
    }
}
