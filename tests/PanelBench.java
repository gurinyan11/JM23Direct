package jp.jm23.panel;

/** No Android dependencies. Exercise every integer position used by the demo. */
public final class PanelBench implements Instruments.Ink {
    private int green, gold, markers;
    private String status="";
    public void line(float x,float y,float x2,float y2,float width,int color) {
        check(Math.min(x,x2)>=0 && Math.max(x,x2)<=1200 && Math.min(y,y2)>=0 && Math.max(y,y2)<=490);
        if(width==7 && color==Instruments.GOLD) markers++;
        if(width==Instruments.BAR && color==Instruments.GREEN) green++;
        if(width==Instruments.BAR && color==Instruments.GOLD) gold++;
    }
    public void text(String s,float x,float y,float size,int color,boolean italic) {
        if(color==Instruments.GOLD) status=s;
    }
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
        panel.drive(null);
        d.map=20;d.load=0;panel.drive(d);
        check(test.green==0 && test.gold==0);
        d.map=110;d.load=25;panel.drive(d);
        check(test.green==30 && test.gold==15);
        d.map=250;d.load=100;panel.drive(d);
        check(test.green==90 && test.gold==75);
        check(Instruments.control(2,false).equals("CLOSED LOOP"));
        check(Instruments.control(7,false).equals("STATE 7"));
        check(Instruments.control(2,true).equals("クローズドループ"));
        for(Caption key:Caption.values())check(!key.en.isEmpty() && !key.ja.isEmpty());
        panel.setJapanese(true);panel.drive(d);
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
