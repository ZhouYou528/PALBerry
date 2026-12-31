package pb;
import net.rim.device.api.system.DeviceInfo;

/** Optional BlackBerry telemetry. No identifiers, permissions or power control. */
final class PowerSample {
    static int read(){
        int mv=DeviceInfo.getBatteryVoltage(),level=DeviceInfo.getBatteryLevel();
        if(mv<=0 || mv>65535 || level<0 || level>100)return 0;
        int status=DeviceInfo.getBatteryStatus();
        return mv | (level<<16) |
            ((status&DeviceInfo.BSTAT_IS_USING_EXTERNAL_POWER)!=0?1<<24:0) |
            ((status&DeviceInfo.BSTAT_LOW)!=0?1<<25:0);
    }
}
