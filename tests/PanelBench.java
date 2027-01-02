package jp.jm23.panel;

import java.util.ArrayList;
import java.util.List;

/** No Android dependencies. Exercise every integer position used by the demo. */
public final class PanelBench implements Instruments.Ink {
    private static final class Stroke {
        final float x, y, x2, y2;
        final int color;

        Stroke(float x,float y,float x2,float y2,int color) {
            this.x=x;
            this.y=y;
            this.x2=x2;
            this.y2=y2;
            this.color=color;
        }
    }
    private final List<Stroke> cells=new ArrayList<>(), glows=new ArrayList<>(), ticks=new ArrayList<>();
    private final List<float[]> scaleLabels=new ArrayList<>();
    private int markers;
    private String status="";
    public void line(float x,float y,float x2,float y2,float width,int color) {
        check(Math.min(x,x2)>=0 && Math.max(x,x2)<=1200 && Math.min(y,y2)>=0 && Math.max(y,y2)<=490);
        if(width==7 && color==Instruments.GOLD) markers++;
        if(width==31.5f) {
            List<Stroke> strokes=(color>>>24)==0xff?cells:glows;
            strokes.add(new Stroke(x,y,x2,y2,color));
        }
        if(color==Instruments.LINE && width==1.6f && x==x2 && Math.abs(y2-y)==6) {
            ticks.add(new Stroke(x,y,x2,y2,color));
        }
    }
    public void text(String s,float x,float y,float size,int color,boolean italic) {
        if(color==Instruments.GOLD) status=s;
        if(size==17 && color==Instruments.DIM && s.matches("20|200|0|100")) {
            scaleLabels.add(new float[]{x,y,s.length()*size*.3f});
        }
    }
    private void drive(Instruments panel,Instruments.Drive d,int mapLit,int loadLit) {
        cells.clear();
        glows.clear();
        ticks.clear();
        scaleLabels.clear();
        panel.drive(d);
        check(cells.size()==120 && glows.size()==mapLit+loadLit);
        check(ticks.size()==22 && scaleLabels.size()==4);
        int glowIndex=0, tickIndex=0;
        for(int row=0;row<2;row++) {
            int lit=row==0?mapLit:loadLit;
            int color=row==0?Instruments.GREEN:Instruments.GOLD;
            for(int i=0;i<60;i++) {
                Stroke cell=cells.get(row*60+i);
                float step=i<32?11:15;
                float left=211+Math.min(i,32)*11+Math.max(0,i-32)*15;
                float mid=316-(i<32?i+.5f:32)*7.75f+40*row;
                check(close(cell.x,left+step*.08f) && close(cell.x2,left+step*.92f));
                check(cell.y==mid && cell.y2==mid);
                check(cell.color==(i<lit?color:Instruments.OFF));
                if(row==1) check(cell.y-cells.get(i).y-31.5f==8.5f);
                if(i<lit) {
                    Stroke glow=glows.get(glowIndex++);
                    check(glow.x==left && glow.x2==left+step && glow.y==mid && glow.y2==mid);
                    check(glow.color==(color&0xffffff|0x24000000));
                }
                if(i%6==0 || i==59) {
                    Stroke tick=ticks.get(tickIndex++);
                    float direction=row==0?-1:1;
                    check((tick.y-mid)*direction==18.75f && (tick.y2-tick.y)*direction==6);
                    if(i==59 || (row==1 && i==0)) {
                        check(Math.abs(tick.x-(left+step*.5f))<=27);
                    } else {
                        check(tick.x==left+step*.5f);
                    }
                    for(float[] label:scaleLabels) {
                        // Reserve extra space around the centered scale numerals.
                        check(Math.abs(tick.x-label[0])>label[2]+1 ||
                            Math.max(tick.y,tick.y2)<label[1]-10 ||
                            Math.min(tick.y,tick.y2)>label[1]+10);
                    }
                }
            }
        }
    }
    private static boolean close(float a,float b) {return Math.abs(a-b)<.001f;}
    public void sprite(int[] p,int rev,int side,float cx,float cy,float size) {
        for(int i=0;i<p.length;i++) if(p[i]!=0){
            int x=i%side, y=i/side;
            check(x>0 && x<side-1 && y>0 && y<side-1);
            float py=cy+size*(y-side/2)/side;
            check(py>0 && py<393);
        }
    }
    private static void check(boolean ok) {if(!ok)throw new AssertionError();}
    public static void main(String[] args) {
        PanelBench test=new PanelBench();
        Instruments panel=new Instruments(test);
        Instruments.Drive d=new Instruments.Drive();
        test.drive(panel,null,0,0);
        d.map=20;d.load=0;test.drive(panel,d,0,0);
        d.map=110;d.load=25;test.drive(panel,d,30,15);
        d.map=250;d.load=100;test.drive(panel,d,60,60);
        check(Instruments.control(2,false).equals("CLOSED LOOP"));
        check(Instruments.control(7,false).equals("STATE 7"));
        check(Instruments.control(2,true).equals("クローズドループ"));
        for(Caption key:Caption.values())check(!key.en.isEmpty() && !key.ja.isEmpty());
        panel.setJapanese(true);test.drive(panel,d,60,60);
        Truck truck=new Truck();
        truck.render(0,0);
        float baseline=truck.hub[3][1]-truck.hub[2][1];
        float front=truck.hub[1][1]-truck.hub[3][1];
        truck.render(10,0);
        check(truck.hub[3][1]-truck.hub[2][1]>baseline);
        truck.render(0,10);
        check(truck.hub[1][1]-truck.hub[3][1]<front);
        Instruments.Attitude a=new Instruments.Attitude();
        panel.tilt(a);
        check(test.status.equals("傾斜・TPMS 未受信") && test.markers==0);
        panel.setJapanese(false);panel.tilt(a);
        check(test.status.equals("TILT / TPMS NO DATA") && test.markers==0);
        a.roll=a.pitch=0;
        panel.tilt(a);
        check(test.status.equals("TPMS NO DATA") && test.markers==2);
        panel.setJapanese(true);
        for(int i=0;i<4;i++){a.pressure[i]="1.65";a.temp[i]="21";}
        for(a.roll=-20;a.roll<=20;a.roll++) for(a.pitch=-20;a.pitch<=20;a.pitch++) {
            try {panel.tilt(a);}
            catch(AssertionError ex){throw new AssertionError("clipped at "+a.roll+", "+a.pitch,ex);}
        }
        a.roll=179; a.pitch=-78;
        panel.tilt(a);
        System.out.println("PASS panel scales, state, wheel directions and 1681 poses");
    }
}
