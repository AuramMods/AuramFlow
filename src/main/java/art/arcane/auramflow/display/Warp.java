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
    private final int sourceOffset, priorOffset;
    private final int shadowPath, shadowEast, shadowSouth, shadowNow, shadowThen;
    private final int timing, policy, protection, weights;
    private final int movement;
    private final Layer.Uniforms layers;
    private final int worldOnly;
    private Refinement refinement;
    private HandMotion hands;
    private DebrisRenderer debris;
    private final int hasDebris;
    private long debrisId = -1;
    private long fieldId = -1, sceneId = -1;
    private boolean light;
    private final int resolve;

    Warp() {
        program = link("warp.vert", "warp.frag");
        resolve = glGetUniformLocation(program, "resolve");
        glUniform1i(glGetUniformLocation(program, "owners"), 10);
        glUniform1i(glGetUniformLocation(program, "chips"), 11);
        hasDebris = glGetUniformLocation(program, "hasDebris");
        glUniform1i(glGetUniformLocation(program, "columns"), 8);
        glUniform1i(glGetUniformLocation(program, "drift"), 9);
        glUniform1i(glGetUniformLocation(program, "flow"), 5);
        layers = new Layer.Uniforms(program);
        worldOnly = glGetUniformLocation(program, "worldOnly");
        transform = glGetUniformLocation(program, "sourceFromTarget");
        priorTransform = glGetUniformLocation(program, "priorFromSource");
        sourceOffset = glGetUniformLocation(program, "sourceOffset");
        priorOffset = glGetUniformLocation(program, "priorOffset");
        shadowPath = glGetUniformLocation(program, "shadowPath");
        shadowEast = glGetUniformLocation(program, "shadowEast");
        shadowSouth = glGetUniformLocation(program, "shadowSouth");
        shadowNow = glGetUniformLocation(program, "shadowNow");
        shadowThen = glGetUniformLocation(program, "shadowThen");
        timing = glGetUniformLocation(program, "timing");
        policy = glGetUniformLocation(program, "policy");
        protection = glGetUniformLocation(program, "protection");
        weights = glGetUniformLocation(program, "weights");
        movement = glGetUniformLocation(program, "movement");
        array = glGenVertexArrays();
        try {
            refinement = new Refinement();
            hands = new HandMotion();
            debris = new DebrisRenderer();
        } catch (RuntimeException failure) {
            close();
            throw failure;
        }
    }

    void prime(FirstDraw scratch) {
        glBindVertexArray(array);
        scratch.target(GL_RGBA16F, false);
        refinement.prime();
        scratch.target(GL_RGBA32F, false);
        hands.prime();
        debris.prime(scratch);
        scratch.target(GL_RGBA8, false);
        glUseProgram(program);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        scratch.window();
    }

    static int link(String fragment) {
        return link("screen.vert", fragment);
    }

    static int link(String vertex, String fragment) {
        return compile(vertex, fragment, shader(fragment));
    }

    static int compile(String vertex, String fragment, String source) {
        int program = glCreateProgram();
        try {
            attach(program, vertex, GL_VERTEX_SHADER, shader(vertex));
            attach(program, fragment, GL_FRAGMENT_SHADER, source);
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

    static String shader(String name) {
        try (var source = Warp.class.getResourceAsStream("/assets/auramflow/shaders/" + name)) {
            if (source == null) throw new IllegalStateException("Missing " + name);
            String text = new String(source.readAllBytes(), StandardCharsets.UTF_8);
            return text.contains("#include \"hud.glsl\"") ? text.replace("#include \"hud.glsl\"", shader("hud.glsl")) : text;
        } catch (IOException failure) {
            throw new IllegalStateException(name, failure);
        }
    }

    private static void attach(int program, String name, int type, String source) {
        int shader = glCreateShader(type);
        try {
            glShaderSource(shader, source);
            glCompileShader(shader);
            if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) throw new IllegalStateException(name + ": " + glGetShaderInfoLog(shader));
            glAttachShader(program, shader);
        } finally {
            glDeleteShader(shader);
        }
    }

    void light(boolean light) { this.light = light; }

    void prepare(Snapshot source, Snapshot before) { solve(source, before, false); }
    void scan(Snapshot source, Snapshot before) { solve(source, before, true); }

    private void solve(Snapshot source, Snapshot before, boolean stationary) {
        boolean match = source.settings.objects && source.surface != 0 && before.surface != 0 && source.follows(before);
        if (source.id == fieldId || !stationary && !match) return;
        bind(source, before);
        if (match && !source.debris.empty() && !before.debris.empty()) {
            if (debris.prepare(source, before, stationary)) debrisId = source.id;
        }
        if (refinement.search(source, before, stationary, match, light)) {
            fieldId = source.id;
            shadow(source, before);
        }
        if (stationary) sceneId = source.id;
    }

    private void shadow(Snapshot source, Snapshot before) {
        glUseProgram(program);
        var current = source.shadow;
        var prior = before.shadow;
        if (current == null || prior == null || Math.abs(current.slopeEast() - prior.slopeEast()) > .04f
                || Math.abs(current.slopeSouth() - prior.slopeSouth()) > .04f) {
            glUniform4f(shadowPath, 0, 0, 0, 0);
            return;
        }
        double rise = current.up() - prior.up();
        float east = (float)(current.east() - prior.east() + current.slopeEast() * rise);
        float south = (float)(current.south() - prior.south() + current.slopeSouth() * rise);
        float travel = east * east + south * south;
        if (travel < .000001f || travel > 1) {
            glUniform4f(shadowPath, 0, 0, 0, 0);
            return;
        }
        var projection = current.receiverToFeet(source.view);
        glUniform4f(shadowEast, projection.m00(), projection.m10(), projection.m20(), projection.m30());
        glUniform4f(shadowSouth, projection.m02(), projection.m12(), projection.m22(), projection.m32());
        glUniform4f(shadowPath, current.height() * current.slopeEast(), current.height() * current.slopeSouth(), east, south);
        var now = source.view.projectOffset(east, 0, south);
        var then = before.view.projectOffset(east, 0, south);
        glUniform3f(shadowNow, now.x, now.y, now.w);
        glUniform3f(shadowThen, then.x, then.y, then.w);
    }

    boolean scanReady() { return refinement.ready() && (sceneId != debrisId || debris.ready()); }
    boolean sceneChanged() { return refinement.changed() || sceneId == debrisId && debris.changed(); }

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


    void draw(Snapshot source, Snapshot before, float fraction, boolean worldMotion, View.Turn turn) {
        draw(source, before, fraction, worldMotion, turn, 0);
    }

    void draw(Snapshot source, Snapshot before, float fraction, boolean worldMotion, View.Turn turn, int destination) {
        var options = source.settings;
        boolean stationary = worldMotion && source.id == sceneId && Math.abs(turn.yaw()) + Math.abs(turn.pitch()) < .001f;
        float advance = worldMotion && source.follows(before) && source.view.distance(before.view) > .00001
                ? fraction : 0;
        var reprojection = source.view.sourceFromTarget(turn);
        bind(source, before);
        boolean fragments = worldMotion && fraction < 0 && source.id == debrisId && options.debug == Settings.Debug.NORMAL;
        if (fragments) debris.draw(source.view, turn, fraction);
        int groups = worldMotion ? source.handGroups(before) : 0;
        glActiveTexture(GL_TEXTURE8);
        if (groups != 0) hands.bind(source, before);
        else glBindTexture(GL_TEXTURE_2D, source.world);
        glViewport(0, 0, source.width, source.height);
        glUseProgram(program);
        glUniform1i(hasDebris, fragments ? 1 : 0);
        boolean joint = source.post != null && source.post.clean() && worldMotion && fraction < 0
                && source.follows(before) && source.surface != 0 && before.surface != 0
                && !stationary && options.debug == Settings.Debug.NORMAL;
        glUniform1i(resolve, joint ? 1 : 0);
        glUniform1i(worldOnly, destination == 0 ? 0 : 1);
        if (destination == 0) layers.bind(source, before, fraction, turn);
        else glBindFramebuffer(GL_DRAW_FRAMEBUFFER, destination);
        boolean refine = fieldId == source.id && (worldMotion || options.debug == Settings.Debug.OBJECTS);
        glActiveTexture(GL_TEXTURE9);
        glBindTexture(GL_TEXTURE_2D, refine ? refinement.drift : source.world);
        glActiveTexture(GL_TEXTURE5);
        glBindTexture(GL_TEXTURE_2D, refine ? refinement.texture : source.world);
        glUniform3f(movement, refine ? .85f : 0f, worldMotion ? fraction : 0,
                stationary ? 1 : !worldMotion || (light || !options.repair) && !refine ? -1 : 0);
        glUniform4f(timing, advance, Settings.residualLimit(source.height), Refinement.DEPTH_TOLERANCE, light ? 0 : options.edge);
        if (advance != 0 && source.surface != 0 && before.surface != 0) {
            var current = source.view.cameraOffset(before.view, -advance);
            var prior = before.view.cameraOffset(source.view, 1 + advance);
            glUniform3f(sourceOffset, current.x, current.y, current.w);
            glUniform3f(priorOffset, prior.x, prior.y, prior.w);
        }
        glUniform4i(policy, source.surface == 0 ? 0 : source.follows(before) ? 2 : 1, options.debug.ordinal(), groups,
                options.portals && source.follows(before) && before.surface != 0 ? 1 : 0);
        glUniform4f(protection, 1, before.surface != 0 ? 1 : 0, .7f, .75f);
        glUniform2f(weights, light || !options.repair ? 0 : .75f, options.repair ? .8f : 0);
        try (var stack = MemoryStack.stackPush()) {
            glUniformMatrix4fv(transform, false, reprojection.get(stack.mallocFloat(16)));
            glUniformMatrix4fv(priorTransform, false, before.view.fromView(source.view).get(stack.mallocFloat(16)));
        }
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }

    @Override public void close() {
        if (debris != null) debris.close();
        if (hands != null) hands.close();
        if (refinement != null) refinement.close();
        glUseProgram(0);
        glDeleteVertexArrays(array);
        glDeleteProgram(program);
    }
}
