package jp.jm23.direct;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

public final class MainActivity extends Activity {
    private static final int CONNECT=23, SAVE=24;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private Button link, logs, drive, tilt, language;
    private boolean japanese=true, showTilt;
    private Dash dash;
    private TiltUsb sensor;
    private WitAngles.Zero zero=WitAngles.RAW;
    private boolean started;
    private File chosen;
    private boolean active;
    private final Runnable tick=new Runnable(){
        @Override public void run() {
            LinkService.Screen s=LinkService.screen;
            if (active!=s.active) {
                active=s.active;
                link.setText(active?"切断":"接続");
                style(link,active?0xFF643B36:0xFF137E70,0x00000000);
                logs.setEnabled(!active);
                logs.setAlpha(active?0.45f:1f);
                dash.setKeepScreenOn(active || showTilt);
            }
            dash.update(s);
            if(showTilt) updateTilt();
            ui.postDelayed(this,showTilt?100:250);
        }
    };
    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    private void style(Button b,int color,int line) {
        GradientDrawable g=new GradientDrawable();
        g.setColor(color); g.setCornerRadius(0); g.setStroke(dp(1),line);
        b.setBackground(g); b.setPadding(0,0,0,0);
    }
    private Button action(LinearLayout row,String label,float weight) {
        Button b=new Button(this);
        b.setText(label); b.setTextSize(16); b.setTextColor(0xFFEAF8F6); b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT_BOLD); b.setSingleLine();
        style(b,0xFF102831,0xFF3F6069);
        b.setStateListAnimator(null);
        b.setAutoSizeTextTypeUniformWithConfiguration(9,16,1,2);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(48),weight);
        lp.leftMargin=dp(3);
        row.addView(b,lp); return b;
    }
    private void select(boolean angles) {
        showTilt=angles;
        drive.setSelected(!angles);
        tilt.setSelected(angles);
        style(drive,angles?0xff0b202c:0xff126068,0);
        style(tilt,angles?0xff126068:0xff0b202c,0);
        language.setText(japanese?"EN":"日本語");
        dash.select(angles,japanese);
        dash.setKeepScreenOn(active || angles);
        if(!angles) sensor.stop();
        else if(started) updateTilt();
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page=new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.BLACK);
        page.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
                    i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            return i;
        });
        LinearLayout row=new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(6),dp(3),dp(6),dp(3));
        TextView heading=new TextView(this);
        heading.setText("JM23 DIRECT");
        heading.setGravity(Gravity.CENTER);
        heading.setTextColor(0xFFACF6E4);
        heading.setTypeface(Typeface.DEFAULT_BOLD,Typeface.BOLD_ITALIC);
        heading.setMaxLines(1);
        heading.setPadding(dp(4),0,dp(4),0);
        heading.setAutoSizeTextTypeUniformWithConfiguration(8,18,1,2);
        row.addView(heading,new LinearLayout.LayoutParams(0,dp(48),1.75f));
        drive=action(row,"走行",1);
        tilt=action(row,"傾斜・TPMS",1.55f);
        language=action(row,"EN",.85f);
        logs=action(row,"ログ",.9f);
        link=action(row,"接続",1);
        style(link,0xFF137E70,0);
        page.addView(row,-1,-2);
        dash=new Dash(this);
        sensor=new TiltUsb(this);
        SharedPreferences reference=getSharedPreferences("wt901c",MODE_PRIVATE);
        if(reference.contains("x") && reference.contains("y"))
            zero=new WitAngles.Zero(reference.getFloat("x",0),reference.getFloat("y",0));
        japanese=state==null || state.getBoolean("japanese",true);
        select(state!=null && state.getBoolean("tilt",false));
        drive.setOnClickListener(v->select(false));
        tilt.setOnClickListener(v->select(true));
        language.setOnClickListener(v->{japanese=!japanese;select(showTilt);});
        page.addView(dash,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(page);
        if (state!=null && state.getString("file")!=null)
            chosen=new File(LinkService.logs(this),state.getString("file"));
        link.setOnClickListener(v->{
            if (LinkService.screen.active) {
                startService(new Intent(this,LinkService.class).setAction(LinkService.STOP));
            } else choose();
        });
        logs.setOnClickListener(v->listLogs());
        dash.setOnClickListener(v->{
            if(showTilt) { tiltMenu(); return; }
            LinkService.Screen s=LinkService.screen;
            Reception rx=s.rx;
            String m=s.caption()+"\n有効応答  "+rx.count()+" 回"
                    +"\n完全  "+rx.clean+"　146 B 警告  "+rx.warned
                    +"\n部分  "+rx.partial+"　無効  "+rx.invalid;
            if (rx.elapsed>=0) m+="\n直近の応答時間  "+rx.elapsed+" ms";
            if (rx.count()!=0) m+="\n最終有効受信から  "+(SystemClock.elapsedRealtime()-rx.last)+" ms";
            if (s.live()) m+=String.format(Locale.US,"\n回転数  %.0f rpm\n噴射時間  %.3f ms\n車速  %d km/h",
                    rx.sample.rpm,rx.sample.injection,rx.sample.speed);
            new AlertDialog.Builder(this).setTitle("通信状態（タップ時点）").setMessage(m)
                    .setPositiveButton("閉じる",null).show();
        });
    }
    @Override protected void onStart() { super.onStart(); started=true; tick.run(); }
    @Override protected void onStop() {
        started=false;
        ui.removeCallbacks(tick);
        sensor.stop();
        super.onStop();
    }
    @Override protected void onDestroy() { sensor.destroy(); super.onDestroy(); }
    private void updateTilt() {
        long now=SystemClock.elapsedRealtime();
        sensor.poll(now);
        dash.attitude(sensor.angles.live(now),zero,sensor.caption(now),sensor.angles.count);
    }
    private void tiltMenu() {
        long now=SystemClock.elapsedRealtime();
        WitAngles.Sample s=sensor.angles.live(now);
        String detail=sensor.details(now);
        if(s!=null) detail+=String.format(Locale.US,
                "\nX %+.2f°　Y %+.2f°\n右下がり %+.2f°　前上がり %+.2f°",
                s.x,s.y,zero.roll(s),zero.pitch(s));
        String[] items={"水平を設定","水平補正を解除","直近30秒の角度をCSV保存","USB 再接続・機器選択"};
        // A platform dialog title can truncate the raw axes on the S8 landscape display.
        TextView report=new TextView(this);
        report.setText(detail);
        report.setTextSize(15);
        report.setTextColor(0xffacf6e4);
        report.setPadding(dp(18),dp(10),dp(18),dp(6));
        ScrollView scroll=new ScrollView(this);
        scroll.addView(report);
        int limit=getResources().getDisplayMetrics().heightPixels/3;
        report.measure(View.MeasureSpec.makeMeasureSpec(getResources().getDisplayMetrics().widthPixels/2,
                View.MeasureSpec.AT_MOST),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        LinearLayout header=new LinearLayout(this);
        header.addView(scroll,-1,Math.min(limit,report.getMeasuredHeight()));
        new AlertDialog.Builder(this).setCustomTitle(header).setItems(items,(d,i)->{
            switch(i) {
                case 0:
                    new AlertDialog.Builder(this).setTitle("現在の姿勢を水平として保存")
                        .setMessage("平坦な場所に停車し、車体が静止してから設定してください。次回起動時もこの基準を使います。")
                        .setPositiveButton("設定",(a,b)->{
                            WitAngles.Zero ref=sensor.angles.reference(SystemClock.elapsedRealtime());
                            if(ref==null) note("受信中に約1秒静止してから設定してください");
                            else storeZero(ref);
                        }).setNegativeButton("戻る",null).show();
                    break;
                case 1:
                    new AlertDialog.Builder(this).setTitle("水平補正を解除しますか？")
                        .setPositiveButton("解除",(a,b)->storeZero(WitAngles.RAW))
                        .setNegativeButton("戻る",null).show();
                    break;
                case 2: saveTilt(); break;
                case 3: reconnectTilt(); break;
            }
        }).setNegativeButton("閉じる",null).show();
    }
    private void storeZero(WitAngles.Zero ref) {
        SharedPreferences.Editor edit=getSharedPreferences("wt901c",MODE_PRIVATE).edit();
        if(ref==WitAngles.RAW) edit.remove("x").remove("y");
        else edit.putFloat("x",(float)ref.x).putFloat("y",(float)ref.y);
        edit.apply();
        zero=ref;
        note(ref==WitAngles.RAW?"水平補正を解除しました":"水平基準を保存しました");
    }
    private void reconnectTilt() {
        try {
            List<android.hardware.usb.UsbDevice> list=sensor.candidates();
            if(list.size()<2) { sensor.retry(-1); return; }
            String[] names=new String[list.size()];
            for(int i=0;i<list.size();i++)
                names[i]="CH340G  #"+list.get(i).getDeviceId()+"  "+list.get(i).getDeviceName();
            new AlertDialog.Builder(this).setTitle("WT901C の変換器を選択")
                    .setItems(names,(d,i)->sensor.retry(list.get(i).getDeviceId()))
                    .setNegativeButton("戻る",null).show();
        } catch(RuntimeException ex) { note("USB機器の取得失敗 "+ex.getMessage()); }
    }
    private void saveTilt() {
        List<WitAngles.Sample> rows=sensor.angles.snapshot();
        if(rows.isEmpty()) { note("角度データがありません"); return; }
        WitAngles.Zero ref=zero;
        new Thread(()->{
            try {
                File log=WitAngles.write(LinkService.logs(this),rows,ref);
                export(log,null);
            } catch(IOException ex) { ui.post(()->note("角度CSV保存失敗 "+ex.getMessage())); }
        },"jm23-tilt-save").start();
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        b.putBoolean("tilt",showTilt);
        b.putBoolean("japanese",japanese);
        if (chosen!=null) b.putString("file",chosen.getName());
        super.onSaveInstanceState(b);
    }
    private void note(String s) { Toast.makeText(this,s,Toast.LENGTH_LONG).show(); }
    private void blocked(String reason) {
        LinkService.screen=new LinkService.Screen(false,"BT / "+reason,Reception.EMPTY);
        note(reason);
        new Thread(()->{
            try (TrialLog log=new TrialLog(LinkService.logs(this))) {
                log.event("BT_UNAVAILABLE","API "+Build.VERSION.SDK_INT+" / "+reason);
            } catch (IOException ex) { ui.post(()->note("CSV記録失敗 "+ex.getMessage())); }
        },"jm23-bt-report").start();
    }
    private boolean allowed() {
        return Build.VERSION.SDK_INT<31 ||
                checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED;
    }
    private void choose() {
        if (!allowed()) {
            requestPermissions(Build.VERSION.SDK_INT>=33?
                    new String[]{Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.POST_NOTIFICATIONS}:
                    new String[]{Manifest.permission.BLUETOOTH_CONNECT},CONNECT);
        } else paired();
    }
    @Override public void onRequestPermissionsResult(int id,String[] keys,int[] results) {
        super.onRequestPermissionsResult(id,keys,results);
        if (id==CONNECT) {
            if (allowed()) paired(); else blocked("「付近のデバイス」の許可が必要です");
        }
    }
    @SuppressLint("MissingPermission")
    private void paired() {
        try {
            BluetoothManager mgr=getSystemService(BluetoothManager.class);
            BluetoothAdapter adapter=mgr==null?null:mgr.getAdapter();
            if (adapter==null) { blocked("Bluetooth アダプターなし"); return; }
            if (!adapter.isEnabled()) { blocked("Bluetooth 無効"); return; }
            List<BluetoothDevice> dev=new ArrayList<>(adapter.getBondedDevices());
            if (dev.isEmpty()) {
                blocked("Android 側のペアリング済み機器がありません"); return;
            }
            String[] labels=new String[dev.size()];
            for (int i=0;i<labels.length;i++) {
                BluetoothDevice d=dev.get(i);
                labels[i]=(d.getName()==null?"名称なし":d.getName())+"   "+d.getAddress();
            }
            new AlertDialog.Builder(this).setTitle("ELM327 を選択")
                    .setItems(labels,(dialog,i)->{
                        if (LinkService.screen.active) return;
                        try {
                            startForegroundService(new Intent(this,LinkService.class)
                                    .putExtra("address",dev.get(i).getAddress()));
                        } catch (RuntimeException e) { blocked("開始失敗 "+e.getMessage()); }
                    }).setNegativeButton("戻る",null).show();
        } catch (RuntimeException e) { blocked("Bluetooth 取得失敗 "+e.getMessage()); }
    }
    private void listLogs() {
        if (LinkService.screen.active) return;
        File[] files=LinkService.logs(this).listFiles((d,n)->n.endsWith(".csv"));
        if (files==null || files.length==0) { note("接続試験の記録はありません"); return; }
        Arrays.sort(files,Collections.reverseOrder());
        String[] labels=new String[files.length];
        for (int i=0;i<files.length;i++) labels[i]=files[i].getName()+"    "+(files[i].length()+1023)/1024+" KB";
        new AlertDialog.Builder(this).setTitle("通信ログ  /  新しい順").setItems(labels,(d,i)->{
            chosen=files[i];
            new AlertDialog.Builder(this).setTitle(chosen.getName()).setMessage("アプリ内の原本を残してコピーします。")
                    .setPositiveButton("Download に保存",(a,b)->export(chosen,null))
                    .setNeutralButton("保存先を選択",(a,b)->{
                        try {
                            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                                    .setType("text/csv").addCategory(Intent.CATEGORY_OPENABLE)
                                    .putExtra(Intent.EXTRA_TITLE,chosen.getName()),SAVE);
                        } catch (ActivityNotFoundException e) { note("保存先選択がない端末です。Download を使用してください"); }
                    }).setNegativeButton("戻る",null).show();
        }).setNegativeButton("閉じる",null).show();
    }
    @Override protected void onActivityResult(int code,int result,Intent data) {
        super.onActivityResult(code,result,data);
        if (code==SAVE && result==RESULT_OK && data!=null && data.getData()!=null && chosen!=null)
            export(chosen,data.getData());
    }
    private void export(File f, Uri target) {
        new Thread(()->{
            ContentResolver cr=getContentResolver();
            Uri dest=target;
            try {
                if (dest==null) {
                    ContentValues values=new ContentValues();
                    values.put(MediaStore.MediaColumns.DISPLAY_NAME,f.getName());
                    values.put(MediaStore.MediaColumns.MIME_TYPE,"text/csv");
                    values.put(MediaStore.MediaColumns.RELATIVE_PATH,"Download/JM23_DIRECT/");
                    values.put(MediaStore.MediaColumns.IS_PENDING,1);
                    dest=cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
                }
                if (dest==null) throw new IOException("保存先を作成できません");
                try (InputStream is=new FileInputStream(f); OutputStream os=cr.openOutputStream(dest,"w")) {
                    if (os==null) throw new IOException("保存先を開けません");
                    byte[] buf=new byte[16384]; int len;
                    while ((len=is.read(buf))!=-1) os.write(buf,0,len);
                }
                if (target==null) {
                    ContentValues done=new ContentValues();
                    done.put(MediaStore.MediaColumns.IS_PENDING,0);
                    if (cr.update(dest,done,null,null)!=1) throw new IOException("公開失敗");
                }
                ui.post(()->note(target==null?"保存完了  Download/JM23_DIRECT/":"CSV 保存完了"));
            } catch (Exception ex) {
                if (target==null && dest!=null) try { cr.delete(dest,null,null); } catch (Exception ignored) {}
                ui.post(()->note("保存失敗  "+ex.getMessage()));
            }
        },"jm23-export").start();
    }
}
