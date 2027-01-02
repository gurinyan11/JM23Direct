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
import android.provider.DocumentsContract;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

public final class MainActivity extends Activity {
    private static final int CONNECT=23, SAVE=24, STORAGE=25, TREE=26;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private Button link, logs, drive, tilt, language;
    private boolean japanese=true, showTilt;
    private Dash dash;
    private LinkService service;
    private UsbHub sensor;
    private boolean bound,resumed,choosing;
    private final ServiceConnection binding=new ServiceConnection(){
        public void onServiceConnected(ComponentName name,IBinder binder) {
            service=((LinkService.Local)binder).get();
            sensor=service.usb;
            link.setEnabled(true);
            activate();
        }
        public void onServiceDisconnected(ComponentName name) {
            service=null;sensor=null;
            link.setEnabled(false);
        }
    };
    private void activate() {
        if(!resumed || service==null || choosing) return;
        SharedPreferences prefs=getSharedPreferences("connections",MODE_PRIVATE);
        if(service.running() && service.ecuEnabled() && service.address()==null && !prefs.getBoolean("shown",false)) {
            prefs.edit().putBoolean("shown",true).apply();
            choose();
        } else service.visible(true);
    }
    private WitAngles.Zero zero=WitAngles.RAW;
    private File chosen;
    private boolean active;
    private String problem;
    private final Runnable tick=new Runnable(){
        @Override public void run() {
            LinkService.Screen s=LinkService.screen;
            if(service!=null && active!=service.running()) {
                active=service.running();
                link.setText(active?"全切断":"接続");
                style(link,active?0xFF643B36:0xFF137E70,0x00000000);

                dash.setKeepScreenOn(active || showTilt);
            }
            String issue=service==null?null:service.logProblem();
            if(!Objects.equals(problem,issue)) {
                boolean warn=problem==null || (issue!=null && !issue.startsWith("ログ欠落"));
                problem=issue;
                logs.setText(issue==null?"ログ":"ログ ⚠");
                logs.setTextColor(issue==null?0xFFEAF8F6:0xFFFFBE56);
                if(warn && issue!=null) note(issue);
            }
            boolean moving=dash.update(s,resumed);
            if(showTilt) updateTilt();
            ui.postDelayed(this,showTilt || moving?100:250);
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
        if(angles) updateTilt();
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
        link.setEnabled(false);
        heading.setOnClickListener(v->devices());
        heading.setContentDescription("機器管理");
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
            if(service==null) return;
            if(service.running()) service.connectAll(false);
            else {
                boolean pick=service.ecuEnabled() && (service.address()==null || !allowed());
                if(pick) service.visible(false);
                service.connectAll(true);
                if(pick) choose();
            }
        });
        logs.setOnClickListener(v->listLogs());
        dash.setOnClickListener(v->{
            if(service==null) return;
            if(showTilt) { tiltMenu(); return; }
            if(service.running() && service.ecuEnabled() && (service.address()==null || !allowed())) {
                choose();return;
            }
            LinkService.Screen s=LinkService.screen;
            Reception rx=s.rx;
            String m=s.caption()+"\n有効応答  "+rx.count()+" 回"
                    +"\n完全  "+rx.clean+"　146 B 警告  "+rx.warned
                    +"\n部分  "+rx.partial+"　無効  "+rx.invalid;
            if (rx.elapsed>=0) m+="\n直近の応答時間  "+rx.elapsed+" ms";
            if (rx.count()!=0) m+="\n最終有効受信から  "+(SystemClock.elapsedRealtime()-rx.last)+" ms";
            if (s.live()) m+=String.format(Locale.US,"\n回転数  %.0f rpm\n噴射時間  %.3f ms\n車速  %d km/h",
                    rx.sample.rpm,rx.sample.injection,rx.sample.speed);
            new AlertDialog.Builder(this).setTitle("通信状態（タップ時点）").setMessage(m+"\n"+sensor.details(SystemClock.elapsedRealtime()))
                    .setNeutralButton("機器管理",(a,b)->devices())
                    .setPositiveButton("閉じる",null).show();
        });
    }
    @Override protected void onStart() {
        super.onStart();
        bound=bindService(new Intent(this,LinkService.class),binding,BIND_AUTO_CREATE);
        tick.run();
    }
    @Override protected void onResume(){ super.onResume(); resumed=true;activate(); }
    @Override protected void onPause(){
        resumed=false;
        if(service!=null) service.visible(false);
        super.onPause();
    }
    @Override protected void onStop() {
        ui.removeCallbacks(tick);
        if(bound) { unbindService(binding);bound=false; }
        service=null;sensor=null;
        super.onStop();
    }
    private void updateTilt() {
        dash.attitude(sensor,zero,SystemClock.elapsedRealtime());
    }
    private void tiltMenu() {
        long now=SystemClock.elapsedRealtime();
        WitAngles.Sample s=sensor.angles.live(now);
        String detail=sensor.details(now);
        if(s!=null) detail+=String.format(Locale.US,
                "\nX %+.2f°　Y %+.2f°\n右下がり %+.2f°　前上がり %+.2f°",
                s.x,s.y,zero.roll(s),zero.pitch(s));
        String[] items={"水平を設定","水平補正を解除","直近30秒の角度をCSV保存","機器管理・USBログ"};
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
                            if(sensor==null)return;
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
                case 3: devices(); break;
            }
        }).setNegativeButton("閉じる",null).show();
    }
    private void storeZero(WitAngles.Zero ref) {
        SharedPreferences.Editor edit=getSharedPreferences("wt901c",MODE_PRIVATE).edit();
        if(ref==WitAngles.RAW) edit.remove("x").remove("y");
        else edit.putFloat("x",(float)ref.x).putFloat("y",(float)ref.y);
        edit.apply();
        zero=ref;
        if(service!=null)service.setZero(ref);
        note(ref==WitAngles.RAW?"水平補正を解除しました":"水平基準を保存しました");
    }
    private void devices() {
        if(service==null) return;
        List<String> labels=new ArrayList<>();
        List<Runnable> actions=new ArrayList<>();
        labels.add("ELM327 を選択  "+(service.address()==null?"未登録":service.address()));
        actions.add(this::choose);
        labels.add("ECU  "+(service.ecuEnabled()?"個別停止":"有効化"));
        actions.add(()->{
            service.enableEcu(!service.ecuEnabled());
            if(service.ecuEnabled() && (service.address()==null || !allowed())) choose();
        });
        for(SensorProfile p:sensor.profiles) {
            labels.add(p.label+"  "+sensor.caption(p,SystemClock.elapsedRealtime())+
                    (sensor.enabled(p)?"  /  個別停止":"  /  有効化"));
            actions.add(()->service.enableUsb(p,!sensor.enabled(p)));
        }
        labels.add("未接続USBの許可・再判定");
        actions.add(()->{sensor.retry();if(!service.running()) note("全切断中です。接続を押してください");});
        labels.add("統合ログ自動出力  "+LogMirror.state(this));
        actions.add(this::mirrorMenu);
        labels.add("USB・TPMS履歴をCSV保存");
        actions.add(this::saveUsb);
        new AlertDialog.Builder(this).setTitle(service.running()?"機器管理":"機器管理（全切断中）")
                .setItems(labels.toArray(new String[0]),(a,i)->{if(service!=null)actions.get(i).run();})
                .setNegativeButton("閉じる",null).show();
    }
    private void mirrorMenu() {
        boolean enabled=!LogMirror.target(this).isEmpty();
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle("統合ログ自動出力")
            .setMessage(LogMirror.state(this)+"\n内部共有ストレージ / "+LogMirror.PATH+
                    "\n旧版を含む全ての終了済み統合CSVを複製します。記録中は終了後に出力します。"+
                    "共有先は他のアプリも読み取れます。原本は残ります。")
            .setPositiveButton(enabled?"再試行":"有効化",(d,w)->{
                if(enabled)LogMirror.request(this);
                else if(Build.VERSION.SDK_INT==29) {
                    if(checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)!=PackageManager.PERMISSION_GRANTED)
                        requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},STORAGE);
                    else storageReady();
                } else selectTree();
            }).setNegativeButton("戻る",null);
        if(enabled)b.setNeutralButton("自動出力を停止",(d,w)->LogMirror.set(this,""));
        b.show();
    }
    private void storageReady() {
        if(Environment.isExternalStorageLegacy() &&
                checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)==PackageManager.PERMISSION_GRANTED)
            LogMirror.set(this,LogMirror.DIRECT);
        else selectTree();
    }
    private void selectTree() {
        note("内部共有ストレージの "+LogMirror.PATH+" を作成・選択してください");
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION),TREE);
        }catch(ActivityNotFoundException e){note("フォルダを選択できません");}
    }
    private void useTree(Uri tree) {
        try {
            if(tree==null || !"com.android.externalstorage.documents".equals(tree.getAuthority()) ||
                    !DocumentsContract.isTreeUri(tree) ||
                    !("primary:"+LogMirror.PATH).equals(DocumentsContract.getTreeDocumentId(tree))) {
                note("選択先が違います。内部共有ストレージの "+LogMirror.PATH+" を選択してください");
                return;
            }
            getContentResolver().takePersistableUriPermission(tree,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            LogMirror.set(this,tree.toString());
            note("統合ログ自動出力 ON");
        } catch(RuntimeException e){note("フォルダの権限取得失敗");}
    }
    private void saveUsb() {
        List<String> rows=sensor.history.snapshot();
        if(rows.isEmpty()){note("USB受信履歴がありません");return;}
        new Thread(()->{
            try { export(UsbHistory.write(LinkService.logs(this),rows),null); }
            catch(IOException ex){ui.post(()->note("USB CSV保存失敗 "+ex.getMessage()));}
        },"jm23-usb-save").start();
    }
    private void saveTilt() {
        if(sensor==null)return;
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
        finishChoice();
        if(!LinkService.screen.active) LinkService.screen=new LinkService.Screen(false,"BT / "+reason,Reception.EMPTY);
        note(reason);
        if(service!=null)service.unavailable(reason);
    }
    private boolean allowed() {
        return Build.VERSION.SDK_INT<31 ||
                checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED;
    }
    private void finishChoice() { choosing=false;activate(); }
    private void choose() {
        if(choosing || service==null) return;
        choosing=true;service.visible(false);
        if (!allowed()) {
            requestPermissions(Build.VERSION.SDK_INT>=33?
                    new String[]{Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.POST_NOTIFICATIONS}:
                    new String[]{Manifest.permission.BLUETOOTH_CONNECT},CONNECT);
        } else paired();
    }
    @Override public void onRequestPermissionsResult(int id,String[] keys,int[] results) {
        super.onRequestPermissionsResult(id,keys,results);
        if(id==STORAGE){storageReady();return;}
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
                        if(service!=null) service.selectEcu(dev.get(i).getAddress());
                    }).setOnDismissListener(d->finishChoice()).setNegativeButton("戻る",null).show();
        } catch (RuntimeException e) { blocked("Bluetooth 取得失敗 "+e.getMessage()); }
    }
    private void listLogs() {
        new Thread(()->{
            File[] files=LinkService.logs(this).listFiles((d,n)->n.endsWith(".csv"));
            if(files==null || files.length==0) {
                ui.post(()->note("ログはまだありません"));return;
            }
            Arrays.sort(files,Collections.reverseOrder());
            // Keep an active session accessible even if the wall clock changed.
            Set<File> open=new HashSet<>();
            for(File f:files) if(TrialLog.recording(f))open.add(f);
            Arrays.sort(files,Comparator.comparing(f->!open.contains(f)));
            String[] labels=new String[files.length];
            for(int i=0;i<files.length;i++) {
                File f=files[i];
                labels[i]=(open.contains(f)?"● 記録中  ":"")+f.getName()+"  "+(f.length()+1023)/1024+" KB";
            }
            ui.post(()->{ if(!isFinishing() && !isDestroyed() && resumed) showLogs(files,labels); });
        },"jm23-log-list").start();
    }
    private void showLogs(File[] files,String[] labels) {
        new AlertDialog.Builder(this).setTitle(problem==null?"通信ログ  /  統合CSV・従来のログ":problem).setItems(labels,(d,i)->{
            chosen=files[i];
            new AlertDialog.Builder(this).setTitle(chosen.getName()).setMessage(TrialLog.recording(chosen)?"通信を続けたまま、保存時点までの記録をコピーします。":"アプリ内の原本を残してコピーします。")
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
        if(code==TREE && result==RESULT_OK && data!=null)useTree(data.getData());
        if (code==SAVE && result==RESULT_OK && data!=null && data.getData()!=null && chosen!=null)
            export(chosen,data.getData());
    }
    private void export(File f, Uri target) {
        new Thread(()->{
            ContentResolver cr=getContentResolver();
            Uri dest=target;
            try {
                long limit=TrialLog.exportLength(f);
                if(limit==0) throw new IOException("空のログです");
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
                    TrialLog.copy(is,os,limit);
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
