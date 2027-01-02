package jp.jm23.direct;

import android.content.Context;
import jp.jm23.panel.CanvasInk;
import jp.jm23.panel.Instruments;
import android.graphics.*;
import android.text.TextUtils;
import android.text.TextPaint;
import android.view.View;


/** Fixed landscape cluster. No Bluetooth, storage or PID math in this view. */
final class Dash extends View {
    private static final int MINT=0xFF62E5C6, FG=0xFFE4F5F5, SUB=0xFFA8C3CC,
            EDGE=0xFF25424D, AMBER=0xFFFFC76D;
    private final TextPaint ink=new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private LinkService.Screen screen=LinkService.screen;
    private boolean live, tilt;
    private final CanvasInk cluster=new CanvasInk();
    private final Instruments.Drive readings=new Instruments.Drive();
    private final Instruments.Attitude sensors=new Instruments.Attitude();
    private String usb="USB 待機";
    private int packets;
    private boolean calibrated;
    private boolean ja;
    void attitude(UsbHub hub,WitAngles.Zero zero,long now) {
        WitAngles.Sample sample=hub==null?null:hub.angles.live(now);
        int available=0;
        for(int i=0;i<4;i++) {
            Tires.Report r=hub==null?null:hub.tires.current(i,now);
            sensors.pressure[i]=r==null?null:r.pressure;
            sensors.temp[i]=r==null?null:r.temp;
            sensors.status[i]=r!=null?r.status(ja):hub!=null && hub.tires.wheels[i]!=null?
                    (ja?"更新停止":"STALE"):null;
            if(sensors.pressure[i]!=null) available++;
        }
        String state=hub==null?"":hub.caption(hub.tpms,now);
        if(!ja) {
            switch(state) {
                case "受信中": state="RX";break;
                case "未受信": state="NO DATA";break;
                case "許可待ち": state="PERMISSION";break;
                case "判定中": state="PROBING";break;
                case "停止": state="OFF";break;
                case "四輪待ち": state="WAITING";break;
            }
        }
        sensors.message="TPMS  "+available+"/4  "+state;
        sensors.complete=available==4;
        sensors.roll=sample==null?null:(int)Math.round(zero.roll(sample));
        sensors.pitch=sample==null?null:(int)Math.round(zero.pitch(sample));
        usb="WT901C "+(hub==null?"":hub.caption(hub.tilt,now));
        packets=hub==null?0:hub.angles.count;
        calibrated=zero!=WitAngles.RAW;
        invalidate();
    }
    private float unit;
    Dash(Context ctx) {
        super(ctx);
        select(false,true);
    }
    void select(boolean showTilt,boolean japanese) {
        tilt=showTilt;ja=japanese;
        cluster.setJapanese(japanese);
        setContentDescription(tilt?"傾斜・TPMS。タップでUSB状態と水平設定":"エンジン・燃料。タップで通信状態");
        invalidate();
    }
    boolean update(LinkService.Screen next,boolean resumed) {
        if(!resumed || !isShown()) return false;
        boolean ok=next.live();
        int speed=!tilt && ok?next.rx.sample.speed:0;
        boolean changed=screen!=next || live!=ok;
        screen=next; live=ok;
        readings.advance(speed);
        if(speed>0 || changed) invalidate();
        return speed>0;
    }
    private void line(Canvas c,float x1,float y1,float x2,float y2) {
        ink.setStyle(Paint.Style.STROKE); ink.setStrokeWidth(Math.max(1,unit*1.35f));
        ink.setStrokeCap(Paint.Cap.BUTT); ink.setColor(EDGE);
        c.drawLine(x1,y1,x2,y2,ink);
    }
    private void text(Canvas c,String s,float x,float y,float size,int color,Paint.Align a,float max) {
        ink.setStyle(Paint.Style.FILL); ink.setTextAlign(a); ink.setColor(color);
        ink.setTypeface(Typeface.DEFAULT); ink.setTextSize(size*unit);
        String visible=TextUtils.ellipsize(s,ink,max,TextUtils.TruncateAt.END).toString();
        c.drawText(visible,x,y-(ink.ascent()+ink.descent())*.5f,ink);
    }
    @Override protected void onDraw(Canvas c) {
        float w=getWidth(),h=getHeight();
        if (w<=0 || h<=0) return;
        unit=Math.min(w/1130f,h/510f);
        float u=unit;
        Ecu.Sample s=live?screen.rx.sample:null;
        if(!tilt && s!=null) {
            readings.map=s.map; readings.load=(int)Math.round(s.load);
            readings.coolant=s.coolant; readings.intake=s.intake;
            readings.volts=s.battery; readings.control=s.control1;
        }
        cluster.draw(c,getWidth(),(int)(h*.865f),s==null?null:readings,tilt?sensors:null);
        line(c,.023f*w,h*.865f,.977f*w,h*.865f);
        float bottom=h*.931f;
        if(tilt) {
            int color=sensors.roll==null?AMBER:MINT;
            ink.setStyle(Paint.Style.FILL); ink.setColor(color); c.drawCircle(.046f*w,bottom,6*u,ink);
            text(c,usb,.065f*w,bottom,22,color,Paint.Align.LEFT,.4f*w);
            text(c,"RX  "+packets,.585f*w,bottom,21,FG,Paint.Align.RIGHT,.14f*w);
            text(c,calibrated?"補正済":"未補正",.682f*w,bottom,20,SUB,Paint.Align.CENTER,.115f*w);
            text(c,"設定・機器管理",.955f*w,bottom,20,FG,Paint.Align.RIGHT,.21f*w);
            return;
        }
        int status=live?(s.overflow || screen.rx.holding ? AMBER : MINT):(screen.active || screen.text.contains("/") ? AMBER : SUB);
        ink.setStyle(Paint.Style.FILL); ink.setColor(status); c.drawCircle(.046f*w,bottom,6*u,ink);
        text(c,screen.caption(),.065f*w,bottom,22,status,Paint.Align.LEFT,.5f*w);
        text(c,"RX   "+screen.rx.count(),.711f*w,bottom,22,FG,Paint.Align.RIGHT,.14f*w);
        text(c,live?Math.round(s.rpm)+"  rpm":"—  rpm",.947f*w,bottom,24,FG,Paint.Align.RIGHT,.22f*w);
    }
}
