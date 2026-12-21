package art.arcane.auramflow.display;

import art.arcane.auramflow.AuramFlow;

import static org.lwjgl.opengl.GL32C.*;

final class Finish implements AutoCloseable {
    private final int array = glGenVertexArrays();
    private final int framebuffer = glGenFramebuffers();
    private final int real = glGenFramebuffers();
    private final int gradeBuffer = glGenFramebuffers();
    private final CameraEffects effects = new CameraEffects();
    private int gradeOnly, useGrade, graded, gradeWidth, gradeHeight;
    private static final View.Turn STILL = new View.Turn(0, 0);
    private PostSource selected;
    private boolean cold;
    private int program, phase, texelSize, worldOnly;
    private Layer.Uniforms layers;
    private int image, width, height;
    private final Shutter shutter = new Shutter();
    private int exposure;
    private long pendingTime;
    private float pendingExposure;

    boolean selected(PostSource source) { return selected == source; }

    boolean active(PostSource source) { return selected(source) && program != 0; }

    boolean needsPrime() { return program != 0 && cold; }

    void prime(FirstDraw scratch) {
        glBindVertexArray(array);
        glUseProgram(program);
        glUniform2f(texelSize, .25f, .25f);
        if (gradeOnly >= 0) {
            scratch.target(GL_RGBA8, false);
            glUniform1i(gradeOnly, 1);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            glUniform1i(gradeOnly, 0);
        }
        scratch.window();
        cold = false;
    }

    boolean select(PostSource source) {
        if (source == selected) return program != 0;
        glUseProgram(0);
        if (program != 0) glDeleteProgram(program);
        program = 0;
        selected = source;
        if (source == null) return false;
        try {
            String fragment = Warp.shader("present.frag").replace("#include \"auram_present.glsl\"", source.fragment());
            program = Warp.compile("screen.vert", source.revision(), fragment);
            glUniform1i(glGetUniformLocation(program, "mergedWorld"), 3);
            glUniform1i(glGetUniformLocation(program, "flowGradedWorld"), 8);
            gradeOnly = glGetUniformLocation(program, "flowGradeOnly");
            useGrade = glGetUniformLocation(program, "flowUseGrade");
            effects.link(program);
            glUniform1i(glGetUniformLocation(program, "flowAether"), source.aether() ? 1 : 0);
            phase = glGetUniformLocation(program, "flowPhase");
            exposure = glGetUniformLocation(program, "flowExposure");
            texelSize = glGetUniformLocation(program, "texelSize");
            worldOnly = glGetUniformLocation(program, "worldOnly");
            glUniform1i(glGetUniformLocation(program, "hudCoverage"), 1);
            layers = new Layer.Uniforms(program);
            cold = true;
            AuramFlow.LOG.info("AuramFlow: presentation {} linked, scale={}", source.revision(), source.scale());
            return true;
        } catch (RuntimeException error) {
            if (program != 0) glDeleteProgram(program);
            program = 0;
            AuramFlow.LOG.warn("AuramFlow: presentation unavailable, keeping standalone final", error);
            return false;
        }
    }

    int target(int columns, int rows) {
        if (width == columns && height == rows) return framebuffer;
        glDeleteTextures(image);
        image = width = height = 0;
        image = Snapshot.allocate(false, columns, rows);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
        try {
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, image, 0);
            if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
                throw new IllegalStateException("Incomplete presentation target");
            width = columns;
            height = rows;
            return framebuffer;
        } finally {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
        }
    }

    boolean direct(Snapshot source, int destination) {
        if (!select(source.post)) return false;
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, real);
        try {
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, destination, 0);
            if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
                throw new IllegalStateException("Incomplete real presentation target");
            draw(source, source, 0, STILL, false, source.view.time());
            int error = glGetError();
            if (error != GL_NO_ERROR) throw new IllegalStateException("Real presentation GL error " + error);
            return true;
        } finally {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, real);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, 0, 0);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
        }
    }

    void draw(Snapshot source, Snapshot before, float fraction, View.Turn turn, boolean synthesized, long sample) {
        if (source.fps != 0) glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
        glViewport(0, 0, source.width, source.height);
        glBindVertexArray(array);
        glUseProgram(program);
        bind(0, source.backdrop == 0 ? source.world : source.backdrop);
        bind(1, source.fps == 0 ? source.world : source.composite);
        bind(2, source.surface == 0 ? source.world : source.surface);
        bind(3, synthesized ? image : source.world);
        bind(4, before.surface == 0 ? source.world : before.surface);
        bind(5, source.noise == 0 ? source.world : source.noise);
        boolean distort = effects.bind(source, before, fraction);
        layers.bind(source, before, fraction, turn);
        glUniform2f(texelSize, 1f / source.width, 1f / source.height);
        glUniform1f(phase, fraction);
        long interval = source.fps == 0 ? source.interval : source.follows(before) && !source.paused && !before.paused
                ? source.view.time() - before.view.time() : 0;
        pendingTime = sample;
        pendingExposure = shutter.exposure(source.id, sample, source.view.time(), interval, System.nanoTime());
        glUniform1f(exposure, pendingExposure);
        if (gradeOnly >= 0) {
            boolean neighbors = distort || exposure >= 0 && pendingExposure > 0;
            if (neighbors) grade(source);
            glUniform1i(useGrade, neighbors ? 1 : 0);
        }
        glUniform1i(worldOnly, source.fps == 0 ? 1 : 0);
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }

    private void grade(Snapshot source) {
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, gradeBuffer);
        bind(8, 0);
        if (gradeWidth != source.width || gradeHeight != source.height) {
            glDeleteTextures(graded);
            graded = gradeWidth = gradeHeight = 0;
            graded = Snapshot.allocate(false, source.width, source.height);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, graded, 0);
            if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
                throw new IllegalStateException("Incomplete grade target");
            gradeWidth = source.width;
            gradeHeight = source.height;
            glBindTexture(GL_TEXTURE_2D, 0);
        }
        glUniform1i(gradeOnly, 1);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        glUniform1i(gradeOnly, 0);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, source.fps == 0 ? real : 0);
        glBindTexture(GL_TEXTURE_2D, graded);
    }

    void submitted(long id, boolean success) {
        if (success) shutter.presented(id, pendingTime, pendingExposure, System.nanoTime());
        pendingTime = 0;
        pendingExposure = 0;
    }

    float exposure() { return pendingExposure; }

    private static void bind(int unit, int texture) {
        glActiveTexture(GL_TEXTURE0 + unit);
        glBindTexture(GL_TEXTURE_2D, texture);
    }

    @Override public void close() {
        glDeleteTextures(graded);
        glDeleteFramebuffers(gradeBuffer);
        glDeleteTextures(image);
        glDeleteFramebuffers(framebuffer);
        glDeleteFramebuffers(real);
        glDeleteVertexArrays(array);
        if (program != 0) glDeleteProgram(program);
    }
}
