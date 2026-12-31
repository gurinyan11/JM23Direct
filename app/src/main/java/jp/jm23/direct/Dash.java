package jp.jm23.direct;

import android.content.Context;
import jp.jm23.panel.CanvasInk;
import jp.jm23.panel.Instruments;
import android.graphics.*;
import android.text.TextUtils;
import android.text.TextPaint;
import android.view.View;
import java.util.Locale;

/** Fixed landscape cluster. No Bluetooth, storage or PID math in this view. */
final class Dash extends View {
    private static final int MINT=0xFF62E5C6, FG=0xFFE4F5F5, SUB=0xFFA8C3CC,
            EDGE=0xFF25424D, MUTED=0xFF75939E, AMBER=0xFFFFC76D;
    private final TextPaint ink=new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect=new RectF();
    private LinkService.Screen screen=LinkService.screen;
    private boolean live;
    private boolean vfd;
    private final CanvasInk cluster=new CanvasInk();
    private final Instruments.Drive readings=new Instruments.Drive();
    void showVfd(boolean enabled) { vfd=enabled; invalidate(); }
    private float unit;
    private float mapNow,loadNow;
    private final Typeface digits=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    Dash(Context ctx) {
        super(ctx); setContentDescription("エンジン・燃料。タップで通信状態");
    }
    void update(LinkService.Screen next) {
        boolean ok=next.live();
        if (screen==next && live==ok) return;
        if (ok && !live) { mapNow=next.rx.sample.map; loadNow=(float)next.rx.sample.load; }
        screen=next; live=ok; invalidate();
    }
    private void line(Canvas c,float x1,float y1,float x2,float y2) {
        ink.setStyle(Paint.Style.STROKE); ink.setStrokeWidth(Math.max(1,unit*1.35f));
        ink.setStrokeCap(Paint.Cap.BUTT); ink.setColor(EDGE);
        c.drawLine(x1,y1,x2,y2,ink);
    }
    private void text(Canvas c,String s,float x,float y,float size,int color,Paint.Align a,float max) {
        ink.setStyle(Paint.Style.FILL); ink.setTextAlign(a); ink.setColor(color);
        ink.setTypeface(size>=30?digits:Typeface.DEFAULT); ink.setTextSize(size*unit);
        String visible=TextUtils.ellipsize(s,ink,max,TextUtils.TruncateAt.END).toString();
        c.drawText(visible,x,y-(ink.ascent()+ink.descent())*.5f,ink);
    }
    private void arc(Canvas c,float x,float y,float r,String name,String value,String label,
                     int low,int high,float position) {
        float pct=Math.max(0,Math.min(1,(position-low)/(high-low)));
        rect.set(x-r,y-r,x+r,y+r);
        ink.setStyle(Paint.Style.STROKE); ink.setStrokeWidth(r*.108f);
        ink.setStrokeCap(Paint.Cap.ROUND); ink.setColor(live?0xFF92ACB7:0xFF294550);
        c.drawArc(rect,135,270,false,ink);
        if (live && pct>0) {
            ink.setColor(MINT);
            c.drawArc(rect,135,270*pct,false,ink);
        }
        for (int i=0;i<=12;i++) {
            double theta=Math.toRadians(135+22.5*i);
            float dx=(float)Math.cos(theta)*r,dy=(float)Math.sin(theta)*r;
            ink.setStrokeWidth(unit*2);
            ink.setColor(i%3==0?SUB:EDGE);
            float a=i%3==0?.82f:.865f;
            c.drawLine(x+dx*a,y+dy*a,x+dx*.9f,y+dy*.9f,ink);
        }
        text(c,name,x,y-.375f*r,23,FG,Paint.Align.CENTER,1.47f*r);
        text(c,value,x,y+.065f*r,72,live?FG:MUTED,Paint.Align.CENTER,r*1.5f);
        text(c,label,x,y+r*.45f,22,SUB,Paint.Align.CENTER,r);
        text(c,""+low,x-r*.72f,y+r*.9f,18,SUB,Paint.Align.CENTER,r*.52f);
        text(c,""+high,x+r*.72f,y+r*.9f,18,SUB,Paint.Align.CENTER,r*.52f);
    }
    private void small(Canvas c,float x,float y,float width,String name,String number,String label,float ratio) {
        text(c,name,x,y,21,SUB,Paint.Align.LEFT,width);
        float cy=y+45*unit;
        text(c,number,x,cy,41,live?FG:MUTED,Paint.Align.LEFT,150*unit);
        text(c,label,x+105*unit,cy+4*unit,22,SUB,Paint.Align.LEFT,46*unit);
        if (ratio<0) return;
        float l=x+153*unit, r=x+width;
        ink.setColor(EDGE);
        rect.set(l,cy-4*unit,r,cy+4*unit); c.drawRoundRect(rect,5*unit,5*unit,ink);
        if (live) {
            rect.right=l+(r-l)*Math.min(1,ratio);
            ink.setColor(MINT); c.drawRoundRect(rect,5*unit,5*unit,ink);
        }
    }
    @Override protected void onDraw(Canvas c) {
        float w=getWidth(),h=getHeight();
        if (w<=0 || h<=0) return;
        unit=Math.min(w/1130f,h/510f);
        float u=unit;
        Ecu.Sample s=live?screen.rx.sample:null;
        if (s!=null && !vfd) {
            mapNow+=(s.map-mapNow)*.24f; loadNow+=(s.load-loadNow)*.24f;
            if (Math.abs(s.map-mapNow)+Math.abs(s.load-loadNow)>.12) postInvalidateOnAnimation();
        }
        if(vfd) {
            if(s!=null) {
                readings.map=s.map; readings.load=(int)Math.round(s.load);
                readings.coolant=s.coolant; readings.intake=s.intake;
                readings.volts=s.battery; readings.control=s.control1;
            }
            cluster.draw(c,getWidth(),(int)(h*.865f),s==null?null:readings,null);
        } else {
            float r=Math.min(.133f*w,.269f*h), cy=h*.326f;
            line(c,.023f*w,1,.977f*w,1);
            arc(c,.183f*w,cy,r,"吸気の絶対圧",live?""+s.map:"—","kPa",20,200,mapNow);
            arc(c,.502f*w,cy,r,"エンジン負荷",live?""+Math.round(s.load):"—","%",0,100,loadNow);
            float x=.709f*w;
            text(c,"航続距離",x,h*.122f,22,SUB,Paint.Align.LEFT,w*.25f);
            text(c,"—",x,h*.225f,56,MUTED,Paint.Align.LEFT,w*.15f);
            text(c,"km",x+105*u,h*.235f,22,SUB,Paint.Align.LEFT,w*.1f);
            line(c,x,h*.306f,.947f*w,h*.306f);
            text(c,"平均燃費",x,h*.37f,22,SUB,Paint.Align.LEFT,w*.25f);
            text(c,"—",x,h*.459f,44,MUTED,Paint.Align.LEFT,w*.13f);
            text(c,"km/L",x+105*u,h*.464f,22,SUB,Paint.Align.LEFT,w*.12f);
            text(c,"燃料積算未接続",x,h*.553f,18,MUTED,Paint.Align.LEFT,w*.27f);
            line(c,.047f*w,h*.622f,.953f*w,h*.622f);
            float y=h*.693f;
            small(c,.058f*w,y,.249f*w,"水温",live?""+s.coolant:"—","°C",live?(s.coolant+40)/170f:0);
            small(c,.379f*w,y,.249f*w,"吸気温",live?""+s.intake:"—","°C",live?(s.intake+40)/140f:0);
            small(c,x,y,.272f*w,"バッテリー電圧",live?String.format(Locale.US,"%.1f",s.battery):"—","V",-1);
        }
        line(c,.023f*w,h*.865f,.977f*w,h*.865f);
        float bottom=h*.931f;
        int status=live?(s.overflow || screen.rx.holding ? AMBER : MINT):(screen.active || screen.text.contains("/") ? AMBER : SUB);
        ink.setStyle(Paint.Style.FILL); ink.setColor(status); c.drawCircle(.046f*w,bottom,6*u,ink);
        text(c,screen.caption(),.065f*w,bottom,22,status,Paint.Align.LEFT,.5f*w);
        text(c,"RX   "+screen.rx.count(),.711f*w,bottom,22,FG,Paint.Align.RIGHT,.14f*w);
        text(c,live?Math.round(s.rpm)+"  rpm":"—  rpm",.947f*w,bottom,24,FG,Paint.Align.RIGHT,.22f*w);
    }
}
