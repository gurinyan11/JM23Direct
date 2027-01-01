package jp.jm23.direct;

import java.util.*;
import java.util.function.*;

/** One catalog entry per supported protocol. No Android or USB I/O in decoders. */
final class SensorProfile {
    interface Decoder {
        void feed(byte[] packet,int length,long elapsed,long epoch,Consumer<Event> out);
        long rejected();
    }
    static final class Event {
        final String hex;
        final long epoch,time;
        final WitAngles.Sample angle;
        final Runnable deliver;
        final TpmsValueDecoder.Reading tire;
        Event(long epoch,long time,String hex,Runnable deliver,TpmsValueDecoder.Reading tire,WitAngles.Sample angle) {
            this.time=time;this.angle=angle;
            this.epoch=epoch; this.hex=hex; this.deliver=deliver; this.tire=tire;
        }
    }
    final String label;
    final int baud,probeMs,timeoutMs;
    final Supplier<Decoder> factory;
    final Runnable clear;
    SensorProfile(String label,int baud,int probeMs,int timeoutMs,Supplier<Decoder> factory,Runnable clear) {
        this.label=label; this.baud=baud; this.probeMs=probeMs; this.timeoutMs=timeoutMs;
        this.factory=factory; this.clear=clear;
    }
    static SensorProfile tilt(WitAngles angles) {
        return new SensorProfile("WT901C",9600,1250,4000,()->new Decoder(){
            final WitAngles.Decoder wit=new WitAngles.Decoder();
            public long rejected(){ return wit.bad; }
            public void feed(byte[] b,int n,long t,long epoch,Consumer<Event> out) {
                wit.feed(b,n,(x,y,hex)->{
                    WitAngles.Sample s=new WitAngles.Sample(t,epoch,x,y,hex);
                    out.accept(new Event(epoch,t,hex,()->angles.add(s),null,s));
                });
            }
        },angles::clear);
    }
    static SensorProfile tpms(Tires tires) {
        return new SensorProfile("TPMS",19200,6000,15000,()->new Decoder(){
            final TpmsFrameParser parser=new TpmsFrameParser();
            long unknown;
            public long rejected(){ return parser.getBadChecksums()+unknown; }
            public void feed(byte[] b,int n,long t,long epoch,Consumer<Event> out) {
                parser.accept(b,n,frame->{
                    TpmsValueDecoder.Reading value=TpmsValueDecoder.decode(frame);
                    if(value==null) {unknown++;return;}
                    Tires.Report report=new Tires.Report(value,t);
                    out.accept(new Event(epoch,t,hex(frame,frame.length),()->tires.add(report),value,null));
                });
            }
        },tires::clear);
    }
    static String hex(byte[] bytes,int n) {
        final String digits="0123456789ABCDEF";
        StringBuilder s=new StringBuilder();
        for(int i=0;i<n;i++) {
            int b=bytes[i]&255;
            if(i!=0) s.append(' ');
            s.append(digits.charAt(b>>>4)).append(digits.charAt(b&15));
        }
        return s.toString();
    }

    /** A partial header, a single packet or a checksum failure cannot assign a port. */
    static final class Probe {
        final Decoder decoder;
        final Consumer<Event> post;
        private Event first;
        private boolean confirmed;
        long last;
        Probe(SensorProfile profile,Consumer<Event> post) {
            decoder=profile.factory.get(); this.post=post;
        }
        boolean confirmed(){ return confirmed; }
        void feed(byte[] b,int n,long elapsed,long epoch) {
            decoder.feed(b,n,elapsed,epoch,event->{
                last=elapsed;
                if(!confirmed) {
                    if(first==null) { first=event;return; }
                    confirmed=true;
                    post.accept(first);first=null;
                }
                post.accept(event);
            });
        }
    }
}
