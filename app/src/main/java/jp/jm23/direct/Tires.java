package jp.jm23.direct;

import java.util.Arrays;
import java.util.Locale;

/** Times refer to USB receiver reports, not RF sensor transmission times. */
final class Tires {
    static final String[] POS={"FL","FR","RL","RR"};
    static final long EXPIRE=8000;
    static final class Report {
        final TpmsValueDecoder.Reading value;
        final long time;
        final String pressure,temp;
        Report(TpmsValueDecoder.Reading r,long t) {
            value=r; time=t;
            boolean ok=(r.flags&0x20)==0 && r.pressureRaw>0 && r.pressureBar<=8
                    && r.temperatureC>=-40 && r.temperatureC<=125;
            pressure=ok?String.format(Locale.US,"%.2f",r.pressureBar):null;
            temp=ok?Integer.toString(r.temperatureC):null;
        }
        String status(boolean ja) {
            int flags=value.flags;
            if((flags&0x20)!=0) return ja?"信号なし":"NO SIGNAL";
            if(pressure==null) return ja?"無効":"NO DATA";
            if((flags&8)!=0) return ja?"漏れ信号":"LEAK";
            if((flags&16)!=0) return ja?"電池低下":"LOW BAT";
            if(flags!=0) return String.format(Locale.US,"0x%02X",flags);
            return null;
        }
    }
    final Report[] wheels=new Report[4];
    int reports,spares;
    void add(Report report) {
        for(int i=0;i<4;i++) if(POS[i].equals(report.value.position)) {
            wheels[i]=report;
            reports++;
            return;
        }
        if("SP".equals(report.value.position)) spares++;
    }
    Report current(int i,long now) {
        Report r=wheels[i];
        return r!=null && now-r.time<EXPIRE?r:null;
    }
    void clear() { Arrays.fill(wheels,null); reports=spares=0; }
}
