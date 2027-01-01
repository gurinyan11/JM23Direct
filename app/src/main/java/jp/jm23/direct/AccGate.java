package jp.jm23.direct;

/** Main-thread only. Coalesce duplicate vendor notices and cancel a pending start on OFF. */
final class AccGate {
    private boolean asleep;
    private long wakeAt=-1;
    private String source;
    void reset(boolean off){asleep=off;wakeAt=-1;source=null;}
    boolean asleep(){return asleep;}
    boolean off(){
        boolean changed=!asleep;
        reset(true);
        return changed;
    }
    void wake(long now,String action) {
        if(!asleep || wakeAt>=0)return;
        wakeAt=now+2000;
        source=action;
    }
    String ready(long now) {
        if(wakeAt<0 || now<wakeAt)return null;
        String reason=source;
        reset(false);
        return reason;
    }
}
