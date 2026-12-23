package team.creative.littletiles.common.math.box;

import team.creative.creativecore.common.util.math.base.Facing;
import team.creative.creativecore.common.util.math.geo.VectorFan;

import java.util.List;

public class LittleTransformableBox extends LittleBox {
    public native VectorFanCache requestCache();

    public static class VectorFanCache {
        public native VectorFanFaceCache get(Facing facing);
    }

    public static class VectorFanFaceCache {
        public VectorFan tiltedStrip1;
        public VectorFan tiltedStrip2;
        public List<VectorFan> axisStrips;
    }
}
