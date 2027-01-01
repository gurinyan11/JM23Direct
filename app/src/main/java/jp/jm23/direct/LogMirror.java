package jp.jm23.direct;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.*;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.Executor;

/** All storage I/O is independent of the foreground service, USB and the CSV writer. */
final class LogMirror {
    static final String PATH="JM23_LOG/DIRECT", DIRECT="direct";
    private static final Executor worker=Executors.newSingleThreadExecutor();
    private static boolean busy,again;
    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("session-export",Context.MODE_PRIVATE);
    }
    static String target(Context c){return prefs(c).getString("target","");}
    static String state(Context c){
        if(target(c).isEmpty())return "OFF";
        return prefs(c).getString("state","待機中");
    }
    static void set(Context c,String path) {
        prefs(c).edit().putString("target",path).putString("state","待機中").apply();
        request(c);
    }
    static synchronized void request(Context c) {
        if(target(c).isEmpty())return;
        if(busy){again=true;return;}
        busy=true;
        Context app=c.getApplicationContext();
        worker.execute(()->{
            try {scan(app);}
            catch(Exception e){report(app,"再試行待ち "+error(e));}
            finally {
                synchronized(LogMirror.class) {
                    busy=false;
                    if(again){again=false;request(app);}
                }
            }
        });
    }
    private static String error(Exception e){
        return e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();
    }
    private static void report(Context c,String message) {
        prefs(c).edit().putString("state",message).apply();
    }
    private static void scan(Context c) throws IOException {
        String path=target(c);
        if(path.isEmpty())return;
        File dir=LinkService.logs(c);
        if(!dir.exists()){report(c,"記録待ち");return;}
        File[] logs=dir.listFiles();
        if(logs==null)throw new IOException("原本一覧の取得失敗");
        Arrays.sort(logs,Collections.reverseOrder());
        SharedPreferences done=c.getSharedPreferences("export-receipts",Context.MODE_PRIVATE);
        String failure=null;
        Saf saf=null;
        int count=0;
        for(File f:logs) {
            if(!path.equals(target(c)))return;
            if(!SessionCopy.candidate(f))continue;
            String key=f.getName();
            if(done.getLong(key,-1L)==f.length()){count++;continue;}
            try {
                SessionCopy copy=SessionCopy.inspect(f);
                if(copy==null)continue;
                report(c,"コピー中 "+copy.name);
                if(DIRECT.equals(path))copy.publish(new File(Environment.getExternalStorageDirectory(),PATH));
                else {
                    if(saf==null)saf=new Saf(c.getContentResolver(),Uri.parse(path));
                    saf.publish(copy);
                }
                done.edit().putLong(key,f.length()).apply();
                count++;
            } catch(SecurityException e){throw e;}
            catch(Exception e){failure=key+" "+error(e);}
        }
        if(path.equals(target(c)))report(c,failure==null?"出力済 "+count+" 件":"再試行待ち "+failure);
    }
    private static final class Saf {
        final ContentResolver resolver;
        final Uri root;
        final Map<String,Uri> index=new HashMap<>();
        Saf(ContentResolver resolver,Uri tree) throws IOException {
            this.resolver=resolver;
            String id=DocumentsContract.getTreeDocumentId(tree);
            root=DocumentsContract.buildDocumentUriUsingTree(tree,id);
            Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);
            try(Cursor cur=resolver.query(children,new String[]{Document.COLUMN_DISPLAY_NAME,
                    Document.COLUMN_DOCUMENT_ID},null,null,null)) {
                if(cur==null)throw new IOException("フォルダを確認できません");
                while(cur.moveToNext())index.put(cur.getString(0),
                        DocumentsContract.buildDocumentUriUsingTree(tree,cur.getString(1)));
            }
        }
        void publish(SessionCopy copy) throws IOException {
            Uri old=index.get(copy.name);
            if(old!=null) {
                copy.verify(resolver.openInputStream(old),copy.write(SessionCopy.SINK));
                return;
            }
            Uri part=DocumentsContract.createDocument(resolver,root,"application/octet-stream",
                    "jm23-"+UUID.randomUUID()+".part");
            if(part==null)throw new IOException("一時ファイル作成失敗");
            boolean renamed=false;
            try {
                byte[] sha;
                try(OutputStream out=resolver.openOutputStream(part,"w")) {
                    if(out==null)throw new IOException("書込失敗");
                    sha=copy.write(out);
                }
                copy.verify(resolver.openInputStream(part),sha);
                Uri dst=DocumentsContract.renameDocument(resolver,part,copy.name);
                if(dst==null)throw new IOException("ファイル名確定失敗");
                renamed=true;
                try(Cursor cur=resolver.query(dst,new String[]{Document.COLUMN_DISPLAY_NAME},null,null,null)) {
                    if(cur==null || !cur.moveToFirst() || !copy.name.equals(cur.getString(0)))
                        throw new IOException("出力ファイル名を確認してください");
                }
            } finally {
                if(!renamed)try{DocumentsContract.deleteDocument(resolver,part);}catch(Exception ignored){}
            }
        }
    }
}
