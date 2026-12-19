package art.arcane.auramflow.display;

import org.joml.Matrix4f;

record PlayerShadow(double east, double up, double south, float height, float slopeEast, float slopeSouth) {
    static PlayerShadow capture(Matrix4f light, double east, double up, double south, float height) {
        if (light == null || Math.abs(light.m12()) < .15f) return null;
        return new PlayerShadow(east, up, south, height, -light.m02() / light.m12(), -light.m22() / light.m12());
    }

    Matrix4f receiverToFeet(View view) {
        double rise = view.up() - up;
        return new Matrix4f().translation((float)(view.east() - east + rise * slopeEast), 0,
                        (float)(view.south() - south + rise * slopeSouth))
                .m10(slopeEast).m12(slopeSouth)
                .rotateY((float)Math.toRadians(-view.yaw() - 180)).rotateX((float)Math.toRadians(-view.pitch()))
                .scale(1 / view.projection().m00(), 1 / view.projection().m11(), -1);
    }
}
