package jp.jm23.panel;

import java.util.Locale;
import static java.lang.Math.*;
import static jp.jm23.panel.Caption.*;

/** 1200 x 490 design coordinates. Only display data enters the renderer. */
public final class Instruments {
    public interface Ink {
        void line(float x,float y,float endX,float endY,float width,int color);
        void text(String s,float x,float midY,float size,int color,boolean italic);
        void sprite(int[] pixels,int revision,int side,float cx,float cy,float size);
    }
    public static final class Drive {
        public int map, load, intake, coolant, control;
        public double volts;
        public String range="---", economy="--.-", odo="------";
        private int roadOffset, bounce;

        public void advance(int speed) {
            if(speed<=0) {
                roadOffset=bounce=0;
                return;
            }
            // Keep each step below half a dash interval to avoid apparent reversal.
            roadOffset=(roadOffset+min(9,1+speed/10))%40;
            bounce=bounce==1?-1:1;
        }
    }
    public static final class Attitude {
        public Integer roll, pitch; // null means no measurement. Zero is a valid angle.
        public final String[] pressure=new String[4], temp=new String[4], status=new String[4];
        public String message;
        public boolean complete;
    }
    static final int BLUE=0xff55dcff, CYAN=0xff69fff2, WHITE=0xffe4faff,
        DIM=0xff88aec2, GRID=0xff102644, LINE=0xff376784, OFF=0xff102a38,
        GREEN=0xff8ff56c, GOLD=0xffffbe56;
    static final float BAR=21*1.5f;
    private boolean japanese;
    public void setJapanese(boolean value){japanese=value;}
    private String name(Caption key){return key.nameFor(japanese);}
    private final Ink g;
    private Truck car, drivingCar;
    public Instruments(Ink ink) {g=ink;}
    private void label(String s,float x,float y,float size) {g.text(s,x,y,size,WHITE,!japanese);}
    private void small(String s,float x,float y,float size) {g.text(s,x,y,size,DIM,false);}
    private void rule(float x,float y,float x2,float y2) {g.line(x,y,x2,y2,1.6f,LINE);}
    private static final int[] FONT={63,6,91,79,102,109,125,7,127,111};
    private static final int[][] SEG={{10,4,51,4},{55,10,55,44},{55,56,55,90},
        {10,96,51,96},{6,56,6,90},{6,10,6,44},{10,50,51,50}};
    // Seven-segment digits with a slight forward rake.
    private void digits(String s,float cx,float cy,float height,int color) {
        float u=height/100, advance=(s.indexOf('.')<0?0:-51)+s.length()*78-9;
        float x=cx-(advance/2+5)*u, y=cy-height/2;
        for(int i=0;i<s.length();i++) {
            char d=s.charAt(i);
            if(d=='.') {g.line(x+2*u,y+94*u,x+14*u,y+94*u,11*u,color); x+=27*u;continue;}
            int mask=d=='-'?64:FONT[d-'0'];
            for(int j=0;j<7;j++) {
                if((mask&(1<<j))==0) continue;
                int[] v=SEG[j];
                float x1=x+(v[0]+(100-v[1])*.12f)*u, x2=x+(v[2]+(100-v[3])*.12f)*u;
                float y1=y+v[1]*u,y2=y+v[3]*u;
                g.line(x1,y1,x2,y2,15*u,color&0xffffff|0x30000000);
                g.line(x1,y1,x2,y2,10*u,color);
            }
            x+=78*u;
        }
    }
    private void temp(float x,String name,int t,int max,boolean valid) {
        label(name,x,31,25);
        small("H",x-45,78,19); small("C",x-45,273,19);
        int lit=valid?round((t+40)*16f/(max+40)):0;
        for(int i=0;i<16;i++) {
            float y=274-i*13;
            g.line(x-26,y,x+26,y,11,i<lit?BLUE:OFF);
            if(i%5==0) rule(x+31,y,x+41,y);
        }
        digits(valid?""+t:"--",x-7,328,44,valid?CYAN:LINE);
        small("°C",x,373,21);
    }
    private static float rampX(int i) {return 211+min(i,32)*11+max(0,i-32)*15;}
    private static float rampY(int i) {return 316-min(i,32)*7.75f;}
    private void ramp(float pct,int channel,int color) {
        float offset=channel*40;
        int lit=round(60*max(0,min(1,pct)));
        for(int i=0;i<60;i++){
            float x=rampX(i), dx=rampX(i+1)-x;
            float y=(rampY(i)+rampY(i+1))*.5f+offset;
            if(i<lit) g.line(x,y,x+dx,y,BAR,color&0xffffff|0x24000000);
            g.line(x+dx*.08f,y,x+dx*.92f,y,BAR,i<lit?color:OFF);
            if(i%6==0 || i==59){
                float d=channel==0?-1:1;
                float tickX=x+dx*.5f;
                // Keep the endpoint ticks clear of the nearby scale labels.
                if(channel==1 && i==0) tickX=x-2;
                if(i==59) tickX=x+dx+19;
                float tickY=y+d*(BAR*.5f+3);
                rule(tickX,tickY,tickX,tickY+d*6);
            }
        }
    }
    private void value(float x,String label,String value,String unit,int color) {
        g.text(label,x-83,54,23,color,!japanese);
        digits(value,x-83,104,47,color);
        small(unit,x-83,152,19);
    }
    private void road(int offset) {
        // Clip both rows of dashes as they travel down and left.
        for(int i=-1;i<4;i++) {
            int start=40*i+offset;
            int left=max(0,start), right=min(160,start+14);
            if(left>=right) continue;
            for(int y=325;y<=348;y+=23) {
                g.line(630-right,y-80+right*.5f,630-left,y-80+left*.5f,4,LINE);
            }
        }
    }
    private void drivingTruck(Drive d) {
        if(drivingCar==null) {
            drivingCar=new Truck();
            drivingCar.render(0,0);
        }
        road(d==null?0:d.roadOffset);
        g.sprite(drivingCar.pixels,drivingCar.revision,Truck.SIZE,550,
                250+(d==null?0:d.bounce),Truck.SIZE*2.56f*.45f);
        label(name(RANGE),550,371,26);
    }
    public void drive(Drive d) {
        boolean ok=d!=null;
        for(int x=200;x<=1000;x+=40) g.line(x,27,x,376,1,GRID);
        for(int y=36;y<=376;y+=40) g.line(200,y,1000,y,1,GRID);
        temp(92,name(INTAKE),ok?d.intake:0,100,ok);
        temp(1108,name(COOLANT),ok?d.coolant:0,130,ok);
        rule(172,55,172,357); rule(1028,55,1028,357);
        value(335,name(MAP),ok?""+d.map:"---","kPa",ok?GREEN:LINE);
        value(463,name(LOAD),ok?""+d.load:"---","%",ok?GOLD:LINE);
        ramp(ok?(d.map-20)/180f:0,0,GREEN);
        ramp(ok?d.load/100f:0,1,GOLD);
        small("20",191,287,17); small("200",982,37,17);
        small("0",221,379,17); small("100",982,137,17);
        // Open brackets echo the vacuum fluorescent cluster without enclosing gauges.
        rule(964,338,964,309); rule(964,338,847,338);
        drivingTruck(d);
        digits(ok?d.range:"---",788,254,109,ok&&!d.range.contains("-")?BLUE:LINE);
        small("km",941,292,27);
        rule(32,402,1168,402);
        label(name(AVG),64,449,japanese?18:21);
        digits(ok?d.economy:"--.-",167,449,39,ok&&!d.economy.contains("-")?CYAN:LINE);
        small("km/L",270,458,19);
        label(name(CONTROL),405,431,20);
        g.text(ok?control(d.control,japanese):"—",405,466,23,ok?CYAN:LINE,false);
        label(name(BAT),582,449,21);
        digits(ok?String.format(Locale.US,"%.1f",d.volts):"--.-",683,449,39,ok?CYAN:LINE);
        small("V",754,458,21);
        label(name(ODO),850,449,japanese?18:21);
        digits(ok?d.odo:"------",1001,449,37,ok&&!d.odo.contains("-")?CYAN:LINE);
        small("km",1138,458,20);
    }
    static String control(int state,boolean japanese) {
        switch(state) {
            case 1: return OPEN.nameFor(japanese);
            case 2: return CLOSED.nameFor(japanese);
            case 4: return CUT.nameFor(japanese);
            case 8: return OPEN_FAIL.nameFor(japanese);
            case 16: return CLOSED_FAIL.nameFor(japanese);
            default: return STATE.nameFor(japanese)+state;
        }
    }
    private void axis(float x,String name,Integer angle,String neg,String pos) {
        label(name,x-142,439,27);
        if(angle==null) {
            digits("--",x+30,439,47,LINE);
            g.text("°",x+82,425,31,LINE,false);
            return;
        }
        g.text(angle==0?"":angle>0?pos:neg,x-50,439,25,GREEN,!japanese);
        digits(""+abs(angle),x+30,439,abs(angle)>=100?34:47,BLUE);
        g.text("°",x+82,425,31,BLUE,false);
        for(int j=-4;j<=4;j++) {
            float a=x+177+j*18;
            g.line(a,439-(j%2==0?9:5),a,439+(j%2==0?9:5),2,j==0?WHITE:LINE);
        }
        float v=x+177+3.6f*max(-20,min(20,angle));
        g.line(v,416,v,429,7,GOLD);
    }
    private static final Caption[] TIRES={FL,FR,RL,RR};
    public void tilt(Attitude d) {
        if(car==null) car=new Truck();
        boolean waiting=d.roll==null || d.pitch==null;
        // Keep the artwork inside its tested travel. Digits retain the full reading.
        car.render(waiting?0:max(-20,min(20,d.roll)),waiting?0:max(-20,min(20,d.pitch)));
        boolean tiresMissing=true;
        for(int i=0;i<4;i++) if(d.pressure[i]!=null || d.temp[i]!=null) tiresMissing=false;
        if(d.message!=null) g.text(d.message,600,31,22,d.complete?CYAN:GOLD,false);
        else if(waiting || tiresMissing) {
            String missing=waiting && tiresMissing ? (japanese?"傾斜・TPMS":"TILT / TPMS")
                    : waiting ? (japanese?"傾斜":"TILT") : "TPMS";
            g.text(japanese?missing+" 未受信":missing+" NO DATA",600,31,22,GOLD,false);
        }
        float zoom=2.56f;
        for(int i=0;i<4;i++) {
            int sign=i%2==0?-1:1;
            float x=600+sign*439, y=i<2?93:290;
            float hx=600+car.hub[i][0]*zoom, hy=193+car.hub[i][1]*zoom;
            float bend=600+sign*279;
            // Far-side leaders pass behind the silhouette; never cross a rear window.
            rule(hx,hy,bend,y+26);
            rule(bend,y+26,x-sign*118,y+26);
            boolean pressure=d.pressure[i]!=null, temperature=d.temp[i]!=null;
            g.line(bend-3,y+26,bend+3,y+26,6,pressure||temperature?CYAN:LINE);
            label(name(TIRES[i]),x-82,y-52,24);
            digits(pressure?d.pressure[i]:"-.--",x-31,y+3,58,pressure?CYAN:LINE);
            small("bar",x+83,y+16,23);
            digits(temperature?d.temp[i]:"--",x+39,y-52,26,temperature?WHITE:LINE);
            small("°C",x+84,y-52,20);
            if(d.status[i]!=null) g.text(d.status[i],x-30,y+56,20,GOLD,false);
        }
        g.sprite(car.pixels,car.revision,Truck.SIZE,600,193,Truck.SIZE*zoom);
        rule(32,393,1168,393);
        axis(275,name(ROLL),d.roll,name(LEFT),name(RIGHT));
        axis(857,name(PITCH),d.pitch,name(DOWN),name(UP));
    }
}
