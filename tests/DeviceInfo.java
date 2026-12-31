package net.rim.device.api.system;

/** Deterministic test data only. Not compiled into PALBerry. */
public final class DeviceInfo {
    public static final int BSTAT_LOW=0x10000000,BSTAT_IS_USING_EXTERNAL_POWER=4;
    public static int getBatteryVoltage(){String value=System.getProperty("pb.testMV");return value==null?4000:Integer.parseInt(value);}
    public static int getBatteryLevel(){return 76;}
    public static int getBatteryStatus(){return 4;}
}
