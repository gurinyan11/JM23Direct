package jp.jm23.direct;

import java.io.*;
import java.nio.file.*;
import java.util.concurrent.atomic.*;

public final class AutoBench {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args) throws Exception {
        AccGate a=new AccGate();
        a.wake(0,"ignored");
        check(a.ready(3000)==null && !a.asleep());
        check(a.off() && !a.off());
        a.wake(10,"ACCON");a.wake(1100,"SCREEN_ON");
        check(a.ready(2000)==null && "ACCON".equals(a.ready(2010)) && a.ready(5000)==null);
        a.off();a.wake(100,"SCREEN_ON");a.off();
        check(a.asleep() && a.ready(5000)==null);
        a.reset(true);a.wake(0,"ACTIVITY_RESUME");
        check("ACTIVITY_RESUME".equals(a.ready(2000)));
        a.off();a.wake(0,"ACCON");a.reset(false);
        check(a.ready(3000)==null);
        File dir=new File(args[0],"raw"), out=new File(args[0],"public");
        AtomicInteger ends=new AtomicInteger();
        TrialLog log=new TrialLog(dir,()->0L,"test",ends::incrementAndGet);
        log.event("TEST","テスト");
        TrialLog.exportLength(waitFile(log));
        check(!SessionCopy.candidate(log.file));
        log.finish("ACC OFF");log.finish("ACC OFF");log.close();
        check(ends.get()==1);
        SessionCopy cp=SessionCopy.inspect(log.file);
        check(cp.name.endsWith("_SESSION.csv"));
        cp.publish(out);cp.publish(out);
        Path saved=new File(out,cp.name).toPath();
        byte[] raw=Files.readAllBytes(log.file.toPath());
        check(java.util.Arrays.equals(raw,Files.readAllBytes(saved)));
        Files.write(saved,new byte[]{42});
        try {cp.publish(out);throw new AssertionError();}catch(IOException expected){}
        check(Files.size(saved)==1);
        Files.write(log.file.toPath(),java.util.Arrays.copyOf(raw,raw.length-4));
        SessionCopy partial=SessionCopy.inspect(log.file);
        check(partial.name.endsWith("_RECOVERED.csv") && partial.size<raw.length-4);
        partial.publish(out);
        check(java.util.Arrays.equals(java.util.Arrays.copyOf(raw,(int)partial.size),
                Files.readAllBytes(new File(out,partial.name).toPath())));
        check(log.file.length()==raw.length-4);
        check(!SessionCopy.candidate(saved.toFile().getParentFile()));
        System.out.println("ACC gate, duplicate OFF, delayed resume, cancelled wake, closed-only export, recovery and conflict OK");
    }
    static File waitFile(TrialLog log) throws Exception {
        for(int i=0;i<200 && log.file==null;i++)Thread.sleep(10);
        if(log.file==null)throw new IOException("no log");
        return log.file;
    }
}
