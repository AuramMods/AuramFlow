package art.arcane.auramflow.display;

import static org.lwjgl.opengl.GL32C.*;

public final class CameraEffects {
    private static final String[] NAMES = {"currentPlayerHealth", "maxPlayerHealth", "oneHeart", "threeHeart",
            "CriticalDamageTaken", "MinorDamageTaken", "exitWater", "isEyeInWater", "hideGUI", "frameTimeCounter"};
    private static final int WATER = 7, HIDE_GUI = 8, TIME = 9;
    private final int[] locations = new int[NAMES.length];
    private int program, aspect, noise;

    private void resolve(int id) {
        program = id;
        for (int index = 0; index < NAMES.length; index++) locations[index] = glGetUniformLocation(id, NAMES[index]);
        aspect = glGetUniformLocation(id, "aspectRatio");
        noise = glGetUniformLocation(id, "noisetex");
    }

    void capture(Snapshot frame, float time) {
        int active = glGetInteger(GL_CURRENT_PROGRAM);
        if (program != active) resolve(active);
        for (int index = 0; index < TIME; index++) {
            int location = locations[index];
            frame.effects[index] = location < 0 ? 0 : index >= WATER ? glGetUniformi(active, location) : glGetUniformf(active, location);
        }
        frame.effects[TIME] = time;
        if (noise >= 0 && frame.noiseRevision != frame.post) {
            int unit = glGetInteger(GL_ACTIVE_TEXTURE);
            try {
                glActiveTexture(GL_TEXTURE0 + glGetUniformi(active, noise));
                frame.copyNoise(glGetInteger(GL_TEXTURE_BINDING_2D));
            } finally {
                glActiveTexture(unit);
            }
        }
    }

    void link(int id) {
        resolve(id);
        glUniform1i(noise, 5);
    }

    boolean bind(Snapshot frame, Snapshot before, float phase) {
        glUniform1f(aspect, (float)frame.width / frame.height);
        boolean distort = false;
        for (int index = 0; index < NAMES.length; index++) {
            int location = locations[index];
            if (location < 0) continue;
            float value = frame.effects[index];
            if (index == WATER || index == HIDE_GUI) {
                glUniform1i(location, (int)value);
                continue;
            }
            if (index >= 2 && phase < 0) {
                float delta = value - before.effects[index];
                if (index != TIME || delta >= 0 && delta < .25f) value += phase * delta;
            }
            glUniform1f(location, value);
            if (index >= 2 && index < WATER && value > 0) distort = true;
        }
        return distort || frame.effects[0] == 0 && frame.effects[1] > 0;
    }
}
