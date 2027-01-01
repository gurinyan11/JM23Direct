package jp.jm23.direct;

import android.hardware.usb.*;
import java.io.*;
import java.util.Locale;

/** Transport only. Never claim an unrelated USB interface or send serial commands. */
final class Ch340Port implements UsbPort {
    static final Driver DRIVER=new Driver(0x1a86,0x7523,Ch340Port::new);
    private final UsbDeviceConnection port;
    private UsbInterface serial;
    private UsbEndpoint in;
    private boolean claimed;
    private Ch340Port(UsbManager manager,UsbDevice device) throws IOException {
        if(!DRIVER.matches(device)) throw new IOException("対象外USB");
        port=manager.openDevice(device);
        if(port==null) throw new IOException("USB を開けません");
        try {
            for(int i=0;i<device.getInterfaceCount() && in==null;i++) {
                UsbInterface it=device.getInterface(i);
                for(int j=0;j<it.getEndpointCount();j++) {
                    UsbEndpoint ep=it.getEndpoint(j);
                    if(ep.getDirection()==UsbConstants.USB_DIR_IN && ep.getType()==UsbConstants.USB_ENDPOINT_XFER_BULK) {
                        serial=it; in=ep; break;
                    }
                }
            }
            if(in==null) throw new IOException("USB 受信端子なし");
            claimed=port.claimInterface(serial,true);
            if(!claimed) throw new IOException("USB 使用中");
        } catch(IOException|RuntimeException e) { port.close(); throw e; }
    }
    public void speed(int baud) throws IOException { configure(port,baud); }
    public byte[] buffer() { return new byte[in.getMaxPacketSize()]; }
    public int read(byte[] bytes) {return port.bulkTransfer(in,bytes,bytes.length,250);}
    public void close() {
        try { if(claimed) port.releaseInterface(serial); }
        finally { port.close(); }
    }

    // CH340G vendor control requests only. No bulk OUT to WT901C.
    // Register reference: Linux drivers/usb/serial/ch341.c, 48 MHz / 64 / 78.
    private static void configure(UsbDeviceConnection c,int baud) throws IOException {
        byte[] version=new byte[2];
        if(c.controlTransfer(0xc0,0x5f,0,0,version,2,750)!=2) throw new IOException("CH340 バージョン取得失敗");
        int rev=version[0]&255;
        command(c,0xa1,0,0);
        // Conventional CH340 clock: 48 MHz / 64 / divisor, bit 7 enables short packets.
        int divisor=(int)Math.round(48000000.0/64/baud);
        if(divisor<2 || divisor>256 || Math.abs(750000.0/divisor-baud)>baud*.02)
            throw new IOException("CH340 非対応速度 "+baud);
        command(c,0x9a,0x1312,((256-divisor)<<8)|(rev>0x27?0x82:0x02));
        if(rev>=0x30) command(c,0x9a,0x2518,0xc3);
        command(c,0xa4,0xffff,0);
    }
    private static void command(UsbDeviceConnection c,int request,int value,int index) throws IOException {
        if(c.controlTransfer(0x40,request,value,index,null,0,750)<0)
            throw new IOException(String.format(Locale.US,"CH340 初期化失敗 %02X/%04X",request,value));
    }
}
