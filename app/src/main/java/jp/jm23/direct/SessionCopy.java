package jp.jm23.direct;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.UUID;

/** Immutable snapshot of a closed private log. Never modify the original. */
final class SessionCopy {
    final File source;
    final String name;
    final long size;
    private SessionCopy(File f,long length,boolean complete) {
        source=f;size=length;
        name=complete?f.getName():f.getName().replace("_SESSION.csv","_RECOVERED.csv");
    }

    static boolean candidate(File f) {
        return f.getName().matches("JM23_[0-9]{8}_[0-9]{6}_[0-9]{3}(_[0-9]+)?_SESSION\\.csv")
                && !TrialLog.recording(f) && f.isFile();
    }
    static SessionCopy inspect(File f) throws IOException {
        if(!candidate(f))return null;
        try(RandomAccessFile in=new RandomAccessFile(f,"r")) {
            byte[] header=("\ufeff"+TrialLog.HEADER+"\r\n").getBytes(StandardCharsets.UTF_8);
            byte[] bytes=new byte[header.length];
            in.readFully(bytes);
            if(!java.util.Arrays.equals(bytes,header))throw new IOException("CSV形式不一致");
            // A process kill may truncate even a multibyte character. Only include complete rows.
            long pos=in.length(),end=-1;
            byte[] block=new byte[4096];
            while(pos>header.length) {
                int n=(int)Math.min(block.length,pos-header.length);
                pos-=n;in.seek(pos);in.readFully(block,0,n);
                for(int i=n-1;i>=0;i--) if(block[i]=='\n') {
                    if(end<0)end=pos+i+1;
                    else {
                        in.seek(pos+i+1);
                        boolean complete=end==in.length() && in.readLine().matches("[0-9]+,SESSION_END,.*");
                        return new SessionCopy(f,end,complete);
                    }
                }
            }
            if(end>0)return new SessionCopy(f,end,false);
            throw new IOException("完全なデータ行なし");
        }
    }
    static final OutputStream SINK=new OutputStream() {
        public void write(int b){}
        public void write(byte[] b,int start,int length){}
    };
    private static MessageDigest digest() {
        try {return MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    byte[] write(OutputStream out) throws IOException {
        MessageDigest md=digest();
        try(InputStream in=new DigestInputStream(new FileInputStream(source),md)) {
            TrialLog.copy(in,out,size);
        }
        return md.digest();
    }
    void verify(InputStream stream,byte[] expected) throws IOException {
        if(stream==null)throw new IOException("読込失敗");
        MessageDigest md=digest();
        try(InputStream in=stream) {
            byte[] b=new byte[32768];long n=0;
            for(int len;(len=in.read(b))>0;) {
                n+=len;if(n>size)break;
                md.update(b,0,len);
            }
            if(n!=size || !MessageDigest.isEqual(md.digest(),expected))
                throw new IOException("同名ファイルまたは内容不一致 "+name);
        }
    }
    void publish(File dir) throws IOException {
        if(!dir.isDirectory() && !dir.mkdirs())throw new IOException("保存先作成失敗");
        File dest=new File(dir,name);
        if(dest.exists()) {
            verify(new FileInputStream(dest),write(SINK));
            return;
        }
        File tmp=new File(dir,"."+UUID.randomUUID()+".part");
        if(!tmp.createNewFile())throw new IOException("一時ファイル作成失敗");
        try {
            byte[] sha;
            try(FileOutputStream out=new FileOutputStream(tmp)) {
                sha=write(out);out.getFD().sync();
            }
            verify(new FileInputStream(tmp),sha);
            java.nio.file.Files.move(tmp.toPath(),dest.toPath());
        } finally {if(tmp.exists())tmp.delete();}
    }
}
