package art.arcane.auramflow.display;

import static org.lwjgl.opengl.GL32C.*;

final class Layer {
    record Uniforms(int region, int pose, int animation) {
        Uniforms(int program) {
            this(glGetUniformLocation(program, "region"), glGetUniformLocation(program, "pose"), glGetUniformLocation(program, "animation"));
            glUniform1i(glGetUniformLocation(program, "under"), 6);
            glUniform1i(glGetUniformLocation(program, "over"), 7);
        }

        void bind(Snapshot source, Snapshot before, float fraction, View.Turn turn) {
            Layer layer = source.layer;
            var current = layer.pose;
            boolean map = current != null && current.type() == Layer.Type.MAP;
            boolean moving = map ? turn.yaw() != 0 || fraction != 0 : fraction != 0 && source.animating(before);
            glActiveTexture(GL_TEXTURE6);
            glBindTexture(GL_TEXTURE_2D, moving ? layer.under : source.world);
            glActiveTexture(GL_TEXTURE7);
            glBindTexture(GL_TEXTURE_2D, moving ? layer.over : source.world);
            if (!moving) {
                glUniform4f(region, 0, 0, 0, 0);
                return;
            }
            glUniform4f(region, layer.left, layer.bottom, current.type().ordinal(), current.clip());
            if (map) {
                float angle = -turn.yaw();
                if (angle == 0 && source.animating(before)) {
                    float delta = View.delta(before.layer.pose.rotation(), current.rotation()) * fraction;
                    angle = Math.max(-8, Math.min(8, delta));
                }
                double radians = Math.toRadians(angle);
                glUniform4f(pose, current.left(), current.top(), current.scale(), 1);
                glUniform4f(animation, 0, 0, (float)Math.cos(radians), (float)Math.sin(radians));
                return;
            }
            var prior = before.layer.pose;
            float amount = fraction;
            float scale = Math.max(.001f, current.scale() + amount * (current.scale() - prior.scale()));
            float opacity = current.opacity() + (current.opacity() - prior.opacity()) * amount;
            if (current.type() == Layer.Type.MENU) opacity = (float)(current.opacity() * Math.pow(current.opacity() / prior.opacity(), amount));
            float alpha = Math.max(0, Math.min(1, opacity));
            boolean book = current.type() == Layer.Type.BOOK;
            glUniform4f(pose, current.left(), current.top(), current.scale() / scale, book ? alpha : alpha / current.opacity());
            glUniform4f(animation, amount * (current.left() - prior.left()), amount * (current.top() - prior.top()),
                    book ? current.opacity() : 1, 0);
        }
    }

    enum Type { NONE, MAP, MENU, BOOK }
    record Pose(Type type, float left, float top, float scale, float opacity, float rotation, float clip) {
        boolean compatible(Pose before) {
            if (before == null || type != before.type || scale <= 0 || before.scale <= 0 || clip != before.clip) return false;
            return switch (type) {
                case MAP -> left == before.left && top == before.top && scale == before.scale
                        && Math.abs(View.delta(before.rotation, rotation)) < 45 && Math.abs(View.delta(before.rotation, rotation)) > .01;
                case MENU -> opacity > .002 && opacity < before.opacity;
                case BOOK -> opacity > .002 && Math.abs(scale - before.scale) < .35f && Math.abs(opacity - before.opacity) < .55f
                        && (left != before.left || top != before.top || scale != before.scale || opacity != before.opacity);
                default -> false;
            };
        }
    }

    Pose pose;
    int under, over, left, bottom, width, height;
    private Pose pending;
    private long lastUse;

    void reset() { pose = pending = null; }
    boolean pending() { return pending != null; }

    void expire(long now) {
        if (under != 0 && now - lastUse > 2_000_000_000L) close();
    }

    void begin(Pose next, int screenWidth, int screenHeight) {
        reset();
        int radius = (int)Math.ceil(next.scale * 1.36f);
        boolean map = next.type == Type.MAP;
        left = map ? Math.max(0, (int)next.left - radius) : 0;
        bottom = map ? Math.max(0, (int)next.top - radius) : 0;
        int columns = (map ? Math.min(screenWidth, (int)next.left + radius) : screenWidth) - left;
        int rows = (map ? Math.min(screenHeight, (int)next.top + radius) : screenHeight) - bottom;
        if (columns <= 0 || rows <= 0) return;
        if (width != columns || height != rows) {
            close();
            width = columns;
            height = rows;
            int bound = glGetInteger(GL_TEXTURE_BINDING_2D);
            int unpack = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
            try {
                glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
                under = Snapshot.allocate(false, width, height);
                over = Snapshot.allocate(false, width, height);
            } finally {
                glBindTexture(GL_TEXTURE_2D, bound);
                glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpack);
            }
        }
        pending = next;
        lastUse = System.nanoTime();
        copy(under, glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING));
    }

    void finish(Type type, int framebuffer) {
        if (pending == null || pending.type != type) return;
        copy(over, framebuffer);
        pose = pending;
        pending = null;
    }

    private void copy(int texture, int framebuffer) {
        int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int bound = glGetInteger(GL_TEXTURE_BINDING_2D);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, framebuffer);
        glBindTexture(GL_TEXTURE_2D, texture);
        glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, left, bottom, width, height);
        glBindTexture(GL_TEXTURE_2D, bound);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
    }

    void close() {
        reset();
        glDeleteTextures(under);
        glDeleteTextures(over);
        under = over = width = height = 0;
    }
}
