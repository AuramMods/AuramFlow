import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.HashMap;
import java.util.Set;
import java.util.regex.Pattern;
import jdk.internal.org.objectweb.asm.*;
import static jdk.internal.org.objectweb.asm.Opcodes.*;

public final class StartupContexts implements ClassFileTransformer {
    private static final Set<String> TARGETS = Set.of("net/minecraftforge/fml/earlydisplay/DisplayWindow",
            "net/minecraftforge/client/loading/ClientModLoader", "net/minecraftforge/client/loading/ForgeLoadingOverlay");

    public static void premain(String args, Instrumentation instrumentation) {
        instrumentation.addTransformer(new StartupContexts());
    }

    @Override
    public byte[] transform(ClassLoader loader, String name, Class<?> type, ProtectionDomain domain, byte[] bytes) {
        if (name == null || !TARGETS.contains(name)) return null;
        var reader = new ClassReader(bytes);
        var writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        reader.accept(new ClassVisitor(ASM8, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String method, String descriptor, String signature, String[] exceptions) {
                var original = super.visitMethod(access, method, descriptor, signature, exceptions);
                if (!Set.of("setupMinecraftWindow", "begin", "render", "close", "m_88315_").contains(method)) return original;
                return new MethodVisitor(ASM8, original) {
                    private void log(String stage) {
                        super.visitFieldInsn(GETSTATIC, "java/lang/System", "out", "Ljava/io/PrintStream;");
                        super.visitLdcInsn("FLOW_CONTEXT " + stage + " ");
                        super.visitMethodInsn(INVOKESTATIC, "org/lwjgl/glfw/GLFW", "glfwGetCurrentContext", "()J", false);
                        super.visitMethodInsn(INVOKESTATIC, "java/lang/Long", "toString", "(J)Ljava/lang/String;", false);
                        super.visitMethodInsn(INVOKEVIRTUAL, "java/lang/String", "concat", "(Ljava/lang/String;)Ljava/lang/String;", false);
                        super.visitMethodInsn(INVOKEVIRTUAL, "java/io/PrintStream", "println", "(Ljava/lang/String;)V", false);
                    }

                    @Override public void visitCode() {
                        super.visitCode();
                        if (!method.equals("setupMinecraftWindow")) log(method);
                    }

                    @Override public void visitInsn(int opcode) {
                        if (method.equals("setupMinecraftWindow") && opcode == LRETURN) log("window");
                        if (method.equals("begin") && opcode == RETURN) log("afterMods");
                        super.visitInsn(opcode);
                    }

                    @Override public void visitMethodInsn(int opcode, String owner, String target, String desc, boolean itf) {
                        if (owner.endsWith("/BufferUploader")) log("overlayDraw");
                        super.visitMethodInsn(opcode, owner, target, desc, itf);
                    }
                };
            }
        }, 0);
        return writer.toByteArray();
    }

    public static void main(String[] args) throws Exception {
        var pattern = Pattern.compile("FLOW_CONTEXT (\\w+) (\\d+)");
        var contexts = new HashMap<String, Long>();
        var counts = new HashMap<String, Integer>();
        try (var lines = Files.lines(Path.of(args[0]))) {
            lines.forEach(line -> {
                var match = pattern.matcher(line);
                if (!match.find()) return;
                String stage = match.group(1);
                long context = Long.parseLong(match.group(2));
                counts.merge(stage, 1, Integer::sum);
                if (context == 0 || contexts.computeIfAbsent(stage, key -> context) != context)
                    throw new AssertionError("Missing or changing context at " + stage + ": " + contexts);
            });
        }
        System.out.println(counts);
        if (!contexts.keySet().containsAll(Set.of("window", "begin", "afterMods", "m_88315_", "overlayDraw", "render", "close")))
            throw new AssertionError("Incomplete Forge startup trace: " + contexts);
        long window = contexts.get("window");
        long game = contexts.get("begin");
        boolean bypass = args.length == 2 && args[1].equals("--native");
        if ((window == game) != bypass || contexts.get("afterMods") != game || contexts.get("m_88315_") != game
                || contexts.get("overlayDraw") != game || contexts.get("render") != window || contexts.get("close") != window
                || counts.get("overlayDraw") != 2 * counts.get("render"))
            throw new AssertionError("Unexpected Forge startup ownership: " + contexts);
        System.out.println("Verified Forge startup contexts: " + contexts);
    }
}
