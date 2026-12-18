package art.arcane.auramflow.display;

import art.arcane.auramflow.Settings;
import org.lwjgl.system.MemoryStack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.lwjgl.opengl.GL32C.*;

final class Warp implements AutoCloseable {
    private final int program;
    private final int array;
    private final int transform, priorTransform;
    private final int timing, policy, protection, weights;
    private final int movement;
    private final int region, pose, animation;
    private Refinement refinement;
    private HandMotion hands;
    private long fieldId = -1, sceneId = -1;
    private boolean light;

    Warp() {
        program = link("warp.vert", "warp.frag");
        glUniform1i(glGetUniformLocation(program, "columns"), 8);
        glUniform1i(glGetUniformLocation(program, "drift"), 9);
        glUniform1i(glGetUniformLocation(program, "flow"), 5);
        glUniform1i(glGetUniformLocation(program, "under"), 6);
        glUniform1i(glGetUniformLocation(program, "over"), 7);
        region = glGetUniformLocation(program, "region");
        pose = glGetUniformLocation(program, "pose");
        animation = glGetUniformLocation(program, "animation");
        transform = glGetUniformLocation(program, "sourceFromTarget");
        priorTransform = glGetUniformLocation(program, "priorFromSource");
        timing = glGetUniformLocation(program, "timing");
        policy = glGetUniformLocation(program, "policy");
        protection = glGetUniformLocation(program, "protection");
        weights = glGetUniformLocation(program, "weights");
        movement = glGetUniformLocation(program, "movement");
        array = glGenVertexArrays();
    }

    static int link(String fragment) {
        return link("screen.vert", fragment);
    }

    static int link(String vertex, String fragment) {
        int program = glCreateProgram();
        try {
            attach(program, vertex, GL_VERTEX_SHADER);
            attach(program, fragment, GL_FRAGMENT_SHADER);
            glLinkProgram(program);
            if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) throw new IllegalStateException(glGetProgramInfoLog(program));
            glUseProgram(program);
            glUniform1i(glGetUniformLocation(program, "world"), 0);
            glUniform1i(glGetUniformLocation(program, "composite"), 1);
            glUniform1i(glGetUniformLocation(program, "surface"), 2);
            glUniform1i(glGetUniformLocation(program, "history"), 3);
            glUniform1i(glGetUniformLocation(program, "priorSurface"), 4);
            return program;
        } catch (RuntimeException failure) {
            glDeleteProgram(program);
            throw failure;
        }
    }

    private static void attach(int program, String name, int type) {
        int shader = glCreateShader(type);
        try (var source = Warp.class.getResourceAsStream("/assets/auramflow/shaders/" + name)) {
            if (source == null) throw new IllegalStateException("Missing " + name);
            glShaderSource(shader, new String(source.readAllBytes(), StandardCharsets.UTF_8));
            glCompileShader(shader);
            if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) throw new IllegalStateException(name + ": " + glGetShaderInfoLog(shader));
            glAttachShader(program, shader);
        } catch (IOException failure) {
            throw new IllegalStateException(name, failure);
        } finally {
            glDeleteShader(shader);
        }
    }

    void light(boolean light) { this.light = light; }

    void prepare(Snapshot source, Snapshot before) { solve(source, before, false); }
    void scan(Snapshot source, Snapshot before) { solve(source, before, true); }

    private void solve(Snapshot source, Snapshot before, boolean stationary) {
        boolean match = source.settings.objects && source.settings.depth && source.surface != 0
                && before.surface != 0 && source.follows(before) && source.settings.objectStrength > 0;
        if (source.id == fieldId || !stationary && !match) return;
        if (refinement == null) refinement = new Refinement();
        bind(source, before);
        if (refinement.search(source, before, stationary, match, light)) fieldId = source.id;
        if (stationary) sceneId = source.id;
    }

    boolean scanReady() { return refinement.ready(); }
    boolean sceneChanged() { return refinement.changed(); }

    private void bind(Snapshot source, Snapshot before) {
        glBindVertexArray(array);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, source.world);
        glActiveTexture(GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D, source.composite);
        glActiveTexture(GL_TEXTURE2);
        glBindTexture(GL_TEXTURE_2D, source.surface != 0 ? source.surface : source.world);
        glActiveTexture(GL_TEXTURE3);
        glBindTexture(GL_TEXTURE_2D, before.world);
        glActiveTexture(GL_TEXTURE4);
        glBindTexture(GL_TEXTURE_2D, before.surface != 0 ? before.surface : before.world);
    }

    private void layer(Snapshot source, Snapshot before, float fraction, View.Turn turn) {
        Layer layer = source.layer;
        boolean rotate = turn != null && turn.yaw() != 0 && layer.pose != null && layer.pose.type() == Layer.Type.MAP;
        boolean moving = rotate || source.animating(before) && fraction != 0;
        glActiveTexture(GL_TEXTURE6);
        glBindTexture(GL_TEXTURE_2D, moving ? layer.under : source.world);
        glActiveTexture(GL_TEXTURE7);
        glBindTexture(GL_TEXTURE_2D, moving ? layer.over : source.world);
        if (!moving) {
            glUniform4f(region, 0, 0, 0, 0);
            return;
        }
        var current = layer.pose;
        var prior = rotate ? current : before.layer.pose;
        var options = source.settings;
        float amount = options.guiStrength * fraction / 100f;
        float angle = (rotate ? -turn.yaw() : View.delta(prior.rotation(), current.rotation()) * fraction) * options.mapStrength / 100f;
        float radians = (float)Math.toRadians(rotate ? angle : Math.max(-options.mapClamp, Math.min(options.mapClamp, angle)));
        float scale = Math.max(.001f, current.scale() + amount * (current.scale() - prior.scale()));
        float opacity = current.opacity() + (current.opacity() - prior.opacity()) * amount;
        if (current.type() == Layer.Type.MENU) opacity = (float)(current.opacity() * Math.pow(current.opacity() / prior.opacity(), amount));
        glUniform4f(region, layer.left, layer.bottom, current.type().ordinal(), current.clip());
        float alpha = Math.max(0, Math.min(1, opacity));
        boolean book = current.type() == Layer.Type.BOOK;
        glUniform4f(pose, current.left(), current.top(), current.scale() / scale, book ? alpha : alpha / current.opacity());
        glUniform4f(animation, amount * (current.left() - prior.left()), amount * (current.top() - prior.top()),
                book ? current.opacity() : (float)Math.cos(radians), (float)Math.sin(radians));
    }

    void draw(Snapshot source, Snapshot before, float fraction, boolean worldMotion, View.Turn preview) {
        var options = source.settings;
        View.Turn turn = preview == null ? source.view.turn(before.view, fraction * options.camera / 100f) : preview;
        boolean stationary = worldMotion && source.id == sceneId && Math.abs(turn.yaw()) + Math.abs(turn.pitch()) < .001f;
        float advance = worldMotion && source.follows(before) && source.view.distance(before.view) > .00001
                ? fraction * options.camera / 100f : 0;
        var reprojection = source.view.sourceFromTarget(turn);
        bind(source, before);
        int groups = worldMotion ? source.handGroups(before) : 0;
        glActiveTexture(GL_TEXTURE8);
        if (groups != 0) {
            if (hands == null) hands = new HandMotion();
            hands.bind(source, before);
        } else glBindTexture(GL_TEXTURE_2D, source.world);
        glViewport(0, 0, source.width, source.height);
        glUseProgram(program);
        layer(source, before, fraction, turn);
        boolean refine = fieldId == source.id && (worldMotion || options.debug == Settings.Debug.OBJECTS);
        glActiveTexture(GL_TEXTURE9);
        glBindTexture(GL_TEXTURE_2D, refine ? refinement.drift : source.world);
        glActiveTexture(GL_TEXTURE5);
        glBindTexture(GL_TEXTURE_2D, refine ? refinement.texture : source.world);
        glUniform3f(movement, refine ? options.objectStrength / 100f : 0f, worldMotion ? fraction : 0,
                stationary ? 1 : !worldMotion || light && !refine || !options.objects && options.repair == 0 && options.history == 0 ? -1 : 0);
        glUniform4f(timing, advance, options.maxMotion, options.depthTolerance / 100f, light ? 0 : options.edge);
        glUniform4i(policy, source.surface == 0 ? 0 : options.depth && source.follows(before) ? 2 : 1, options.debug.ordinal(), groups,
                options.portals && source.follows(before) && before.surface != 0 ? 1 : 0);
        glUniform4f(protection, options.reactive ? 1 : 0, options.distant ? 1 : 0, options.transparency / 100f, options.particles / 100f);
        glUniform2f(weights, light ? 0 : options.repair / 100f, options.history / 100f);
        try (var stack = MemoryStack.stackPush()) {
            glUniformMatrix4fv(transform, false, reprojection.get(stack.mallocFloat(16)));
            glUniformMatrix4fv(priorTransform, false, before.view.sourceFromTarget(source.view, -1).get(stack.mallocFloat(16)));
        }
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }

    @Override public void close() {
        if (hands != null) hands.close();
        if (refinement != null) refinement.close();
        glUseProgram(0);
        glDeleteVertexArrays(array);
        glDeleteProgram(program);
    }
}
