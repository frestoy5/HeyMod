/*
 * Compile-time stub for QQ's QZone LBS data container.
 * Only used to compile the ported QQ 空间自定义位置 feature; the real class is
 * loaded from the host QQ process at runtime.
 */

package cooperation.qzone;

public class LbsDataV2 {

    public static class GpsInfo {
        public int lat;
        public int lon;
    }

    public static class PoiInfo {
        public String poiName;
        public String address;
        public String poiId;
        public GpsInfo gpsInfo;
    }

    public LbsDataV2() {
    }
}
