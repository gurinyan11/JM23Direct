package jp.jm23.direct;

import android.hardware.usb.*;
import java.io.*;

/** A transport may support multiple sensor profiles, including identical VID/PID.
 * Only registered drivers can open a device. One reader owns the entire port. */
interface UsbPort extends Closeable {
    interface Open { UsbPort open(UsbManager manager,UsbDevice device) throws IOException; }
    final class Driver {
        final int vendor,product;
        final Open factory;
        Driver(int vendor,int product,Open open) {
            this.vendor=vendor;this.product=product;this.factory=open;
        }
        boolean matches(UsbDevice d) {
            return vendor==d.getVendorId() && product==d.getProductId();
        }
    }
    void speed(int baud) throws IOException;
    byte[] buffer();
    int read(byte[] block) throws IOException;
}
