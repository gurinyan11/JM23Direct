package jp.jm23.panel;

import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.Locale;

/** Offline fixture. Not part of the Direct APK. */
public final class PreviewActivity extends Activity {
    private Cluster cluster;
    private Button drive,tilt,play;
    private boolean automatic, angles, resumed;
    private boolean japanese=true;
    private int frame;
    private final Runnable pulse=new Runnable(){
        @Override public void run(){
            if(!resumed || !automatic) return;
            cluster.step(++frame);
            cluster.postDelayed(this,80);
        }
    };
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private Button button(LinearLayout bar,String title,float weight){
        Button b=new Button(this);
        b.setAllCaps(false); b.setSingleLine(); b.setPadding(0,0,0,0);
        b.setAutoSizeTextTypeUniformWithConfiguration(9,16,1,2);
        b.setStateListAnimator(null); b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setText(title); b.setTextColor(Instruments.WHITE);
        b.setBackgroundColor(0xff0b202c);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(48),weight);
        lp.leftMargin=dp(3);bar.addView(b,lp);
        return b;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        LinearLayout page=new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);page.setBackgroundColor(Color.BLACK);
        page.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
                i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            return i;
        });
        LinearLayout row=new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(6),dp(3),dp(6),dp(3));
        TextView title=new TextView(this);
        title.setSingleLine();title.setText("JM23   DEMO");
        title.setTextColor(Instruments.GOLD);title.setGravity(Gravity.CENTER);
        title.setTypeface(Typeface.DEFAULT_BOLD,Typeface.BOLD_ITALIC);
        title.setAutoSizeTextTypeUniformWithConfiguration(10,19,1,2);
        row.addView(title,new LinearLayout.LayoutParams(0,dp(48),1.5f));
        drive=button(row,"走行",1);tilt=button(row,"傾斜・TPMS",1.55f);
        play=button(row,"自動再生",1.25f);
        Button language=button(row,"EN",.85f);
        Button reset=button(row,"初期値",1);
        page.addView(row,-1,-2);
        cluster=new Cluster(this);
        page.addView(cluster,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(page);
        drive.setOnClickListener(v->select(false));
        tilt.setOnClickListener(v->select(true));
        play.setOnClickListener(v->animatePanel(!automatic));
        reset.setOnClickListener(v->{animatePanel(false);frame=0;cluster.reset();});
        cluster.ink.setJapanese(japanese);
        language.setOnClickListener(v->{
            japanese=!japanese;
            language.setText(japanese?"EN":"日本語");
            cluster.ink.setJapanese(japanese);
            cluster.invalidate();
        });
        select(false);
    }
    private void select(boolean next){
        angles=next;
        drive.setBackgroundColor(next?0xff0b202c:0xff126068);
        tilt.setBackgroundColor(next?0xff126068:0xff0b202c);
        drive.setSelected(!next);tilt.setSelected(next);
        cluster.setContentDescription(next?"仮の傾斜・空気圧。左右でロール、上下でピッチ":"仮の走行値。左右で吸気圧、上下で負荷率");
        cluster.invalidate();
    }
    private void animatePanel(boolean run){
        automatic=run;
        play.setText(run?"一時停止":"自動再生");
        cluster.removeCallbacks(pulse);
        if(run && resumed) cluster.post(pulse);
    }
    @Override protected void onResume(){super.onResume();resumed=true;animatePanel(automatic);}
    @Override protected void onPause(){resumed=false;cluster.removeCallbacks(pulse);super.onPause();}

    private final class Cluster extends View {
        private final CanvasInk ink=new CanvasInk();
        private final Instruments.Drive motor=new Instruments.Drive();
        private final Instruments.Attitude pose=new Instruments.Attitude();
        private final int[] cold={165,165,181,182};
        private float downX,downY;
        private int startX,startY;
        Cluster(Context ctx){super(ctx);reset();}
        void reset(){
            motor.map=132;motor.load=64;motor.intake=24;motor.coolant=87;motor.control=2;
            motor.volts=14.1;motor.range="236";motor.economy="10.2";motor.odo="088631";
            pose.roll=0;pose.pitch=0;
            tires(0);invalidate();
        }
        private void tires(int delta){
            for(int i=0;i<4;i++){
                pose.pressure[i]=String.format(Locale.US,"%.2f",(cold[i]+delta)/100.0);
                pose.temp[i]=Integer.toString(20+i+delta);
            }
        }
        void step(int n){
            double t=n*.08;
            if(angles){
                pose.roll=(int)Math.round(15*Math.sin(t*.92));
                pose.pitch=(int)Math.round(13*Math.sin(t*.61));
                if(n%12==0) tires((int)Math.round(3*Math.sin(t*.4)));
            }else {
                motor.map=(int)Math.round(108+80*Math.sin(t*.91));
                motor.load=(int)Math.round(50+46*Math.sin(t*.91+.4));
                motor.control=motor.load<10?4:motor.load>85?1:2;
                motor.intake=(int)Math.round(26+8*Math.sin(t*.32));
                motor.coolant=(int)Math.round(85+4*Math.sin(t*.23));
                motor.volts=14+.3*Math.cos(t*.68);
            }
            invalidate();
        }
        @Override protected void onDraw(Canvas c){
            ink.draw(c,getWidth(),getHeight(),motor,angles?pose:null);
        }
        @Override public boolean performClick(){super.performClick();return true;}
        @Override public boolean onTouchEvent(MotionEvent e){
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    animatePanel(false);
                    downX=e.getX();downY=e.getY();
                    startX=angles?pose.roll:motor.map;startY=angles?pose.pitch:motor.load;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float x=(e.getX()-downX)/getWidth(),y=(downY-e.getY())/getHeight();
                    if(angles){
                        pose.roll=clamp(startX+Math.round(x*50),-20,20);
                        pose.pitch=clamp(startY+Math.round(y*48),-20,20);
                    }else{
                        motor.map=clamp(startX+Math.round(x*240),20,200);
                        motor.load=clamp(startY+Math.round(y*140),0,100);
                    }
                    invalidate();return true;
                case MotionEvent.ACTION_UP: return performClick();
                default: return true;
            }
        }
        private int clamp(int n,int min,int max){return Math.min(max,Math.max(min,n));}
    }
}
