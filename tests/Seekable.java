package net.rim.device.api.io;
public interface Seekable {
    long getPosition() throws java.io.IOException;
    void setPosition(long pos) throws java.io.IOException;
}
