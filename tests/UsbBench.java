package jp.jm23.direct;
import java.util.*;
import java.util.concurrent.*;
class Build { static class VERSION { static int SDK_INT; } }
class Looper { static Looper getMainLooper(){return new Looper();} }
class Handler { static Queue<Runnable> queue=new ConcurrentLinkedQueue<>(); Handler(Looper l){} void post(Runnable r){queue.add(r);} static void drain(){while(!queue.isEmpty()) queue.remove().run();}}
class SystemClock { static long elapsedRealtime(){return System.nanoTime()/1000000;} static void sleep(int ms){try{Thread.sleep(ms);}catch(Exception ex){}}}
class Intent { int id; Intent(String s){} Intent setPackage(String s){return this;} Intent putExtra(String k,int id){this.id=id;return this;} int getIntExtra(String k,int fallback){return id;} }
class IntentFilter { IntentFilter(String name){} }
class PendingIntent { static int FLAG_IMMUTABLE=1,FLAG_UPDATE_CURRENT=2; Intent i; static PendingIntent getBroadcast(Context c,int id,Intent i,int flags){ PendingIntent p=new PendingIntent();p.i=i;return p;} }
abstract class BroadcastReceiver { abstract void onReceive(Context ctx, Intent i); }
class Context { static int RECEIVER_NOT_EXPORTED=4; static BroadcastReceiver receiver; UsbManager m=new UsbManager(); UsbManager getSystemService(Class<?> c){return m;} String getPackageName(){return "test";} void registerReceiver(BroadcastReceiver b,IntentFilter f,int... opts){receiver=b;} void unregisterReceiver(BroadcastReceiver b){receiver=null;} }
class UsbManager {
    LinkedHashMap<String,UsbDevice> map=new LinkedHashMap<>();
    Set<Integer> allowed=new HashSet<>();
    List<UsbDeviceConnection> ports=new CopyOnWriteArrayList<>();
    PendingIntent pending;int requests;
    Map<String,UsbDevice> getDeviceList(){return map;}
    boolean hasPermission(UsbDevice d){return allowed.contains(d.id);}
    void requestPermission(UsbDevice d,PendingIntent p){
        assert d.id!=1 && pending==null;
        requests++;pending=p;
    }
    void answer(){PendingIntent p=pending;pending=null;Context.receiver.onReceive(null,p.i);}
    UsbDeviceConnection openDevice(UsbDevice d){
        assert d.id!=1 && hasPermission(d);
        UsbDeviceConnection port=new UsbDeviceConnection();port.id=d.id;ports.add(port);return port;
    }
}
class UsbConstants {static int USB_DIR_IN=128,USB_ENDPOINT_XFER_BULK=2;}
class UsbDevice {int id; UsbDevice(int id){this.id=id;} int getDeviceId(){return id;} int getVendorId(){return id==1?0x1234:id==4?0xeeee:0x1a86;} int getProductId(){return 0x7523;} int getInterfaceCount(){return 1;} UsbInterface getInterface(int i){return new UsbInterface();} }
class UsbEndpoint {int index; UsbEndpoint(int i){index=i;} int getDirection(){return index==1?128:0;} int getType(){return 2;} int getMaxPacketSize(){return 32;} }
class UsbInterface {int getEndpointCount(){return 2;} UsbEndpoint getEndpoint(int i){return new UsbEndpoint(i);} }
class UsbDeviceConnection {
    int ctrls,n; volatile boolean closed,released;
    void close(){closed=true;} boolean claimInterface(UsbInterface it,boolean b){return true;}
    boolean releaseInterface(UsbInterface it){released=true;return true;}
    int controlTransfer(int type,int req,int val,int index,byte[] data,int len,int t){
        ctrls++;
        if(req==0x5f){data[0]=0x30;return 2;}
        if(val==0x1312){assert index==0xb282 || index==0xd982;speed=index;}
        if(val==0x2518)assert index==0xc3;
        return 0;
    }
    int speed,id;
    int bulkTransfer(UsbEndpoint e,byte[] block,int size,int timeout) {
        assert e.index==1 && ctrls%5==0 && !released;
        SystemClock.sleep(20);
        if(id==3 && speed==0xd982){
            byte[] b=SensorBench.flags(0);
            System.arraycopy(b,0,block,0,b.length);return b.length;
        }
        if(id==2 && speed==0xb282) {
            byte[] b=SensorBench.hex(n++%2==0?"55 53 BE FF A9":"FF 6F 12 12 47 E7");
            System.arraycopy(b,0,block,0,b.length);return b.length;
        }
        return -1;
    }
}
public class UsbBench {
    static void pump(long ms){
        long t=SystemClock.elapsedRealtime();
        do {SystemClock.sleep(10);Handler.drain();} while(SystemClock.elapsedRealtime()-t<ms);
    }
    public static void main(String[] args) throws Exception {
        for(int api:new int[]{29,35}){
            Build.VERSION.SDK_INT=api;
            Context c=new Context(); UsbManager m=c.m; UsbHub hub=new UsbHub(c);
            java.io.File dir=java.nio.file.Files.createTempDirectory("jm23-usb-").toFile();
            TrialLog log=new TrialLog(dir,SystemClock::elapsedRealtime,"TEST");
            hub.history.session=log;
            try {
                m.map.put("other",new UsbDevice(1));hub.scan(true);assert m.requests==0;
                int first=api==29?2:3;
                m.map.put("A",new UsbDevice(first));m.map.put("B",new UsbDevice(5-first));
                hub.scan(false);assert m.requests==0;
                hub.scan(true);hub.scan(true);assert m.requests==1;
                m.answer();hub.scan(true);assert m.requests==2;
                m.allowed.add(5-first);m.answer();hub.scan(true);hub.scan(true);
                pump(150);assert m.requests==2 && m.ports.size()==1;
                hub.retry();hub.scan(true);assert m.requests==3;
                m.allowed.add(first);m.answer();pump(150);hub.scan(true);pump(1800);
                assert hub.tires.reports>0 && hub.angles.count>0:hub.details(SystemClock.elapsedRealtime());
                int count=hub.angles.count;
                m.map.remove(first==3?"A":"B");hub.scan(true);pump(200);
                assert hub.tires.reports==0 && hub.angles.count>count;
                m.map.put("tp",new UsbDevice(3));hub.scan(true);pump(1750);
                assert hub.tires.reports>0;
                int reports=hub.tires.reports;
                hub.enable(hub.tilt,false);hub.scan(true);pump(200);
                assert hub.angles.count==0 && hub.tires.reports>reports;
                hub.enable(hub.tilt,true);hub.scan(true);pump(300);
                assert hub.angles.count>0;
                hub.stop();pump(200);
                assert hub.angles.count==0 && hub.tires.reports==0;
                for(UsbDeviceConnection port:m.ports)assert port.closed && port.released;
                hub.scan(true);pump(1800);
                assert hub.tires.reports>0 && hub.angles.count>0;
                // A third protocol and transport use the same lifecycle without changing UsbHub.
                int[] received={0};
                UsbPort.Driver driver=new UsbPort.Driver(0xeeee,0x7523,(mgr,dev)->new UsbPort(){
                    public void speed(int baud){assert baud==4800;}
                    public byte[] buffer(){return new byte[1];}
                    public int read(byte[] block){SystemClock.sleep(25);block[0]=42;return 1;}
                    public void close(){}
                });
                SensorProfile extra=new SensorProfile("TEST",4800,500,2000,()->new SensorProfile.Decoder(){
                    public long rejected(){return 0;}
                    public void feed(byte[] b,int n,long t,long epoch,java.util.function.Consumer<SensorProfile.Event> out){
                        if(n==1 && b[0]==42)out.accept(new SensorProfile.Event(epoch,t,"2A",()->received[0]++,null,null));
                    }
                },()->received[0]=0);
                hub.register(driver,extra);
                count=hub.angles.count;reports=hub.tires.reports;
                m.map.put("extra",new UsbDevice(4));m.allowed.add(4);hub.scan(true);pump(300);
                assert received[0]>1 && hub.tires.reports>reports && hub.angles.count>count;
                m.map.remove("extra");hub.scan(true);pump(100);
                assert received[0]==0 && hub.angles.count>count && hub.tires.reports>reports;
                System.out.println("PASS simulated dual CH340 API "+api+" permission, detach, resume, stop and third USB profile");
            } finally {hub.destroy();pump(150);log.close();}
            List<String> rows=java.nio.file.Files.readAllLines(log.file.toPath());
            for(String type:new String[]{"WT901C","TPMS","TEST"}) {
                assert rows.stream().anyMatch(r->r.contains(",FRAME,") && r.contains(","+type+","));
                assert rows.stream().anyMatch(r->r.contains(",CLOSE,") && r.contains(","+type+","));
            }
            assert log.lost==0 && dir.list().length==1;
            java.nio.file.Files.delete(log.file.toPath());java.nio.file.Files.delete(dir.toPath());
            System.out.println("PASS all three USB profiles share one CSV, simulated API "+api);
        }
    }
}
