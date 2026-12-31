package net.rim.device.api.media.control;
public interface StreamingBufferControl extends javax.microedition.media.Control {
    void setBufferTime(int ms);
    void flush();
}
