package art.arcane.auramflow.display;

import java.util.regex.Pattern;

public record PostSource(String fragment, boolean aether, boolean clean, String revision, float scale) {
    private static final Pattern SCALE = Pattern.compile("\\bconst\\s+float\\s+auramRenderScale\\s*=\\s*(0?\\.\\d+|1(?:\\.0*)?)\\s*;");

    int extent(int pixels) {
        return Math.max(1, (int)Math.ceil(pixels * scale - .5f));
    }

    int motionStep(int width, int height, int nativeStep) {
        int longest = Math.max(width, height);
        return extent(longest) * 4 <= longest * 3 ? Math.max(8, nativeStep) : nativeStep;
    }

    public interface Provider {
        String auramflow$presentation();
    }

    public static PostSource resolve(Provider pack, String grade) {
        if (!grade.contains("auramPresentationV1")) return null;
        String fragment = pack.auramflow$presentation();
        if (fragment == null || fragment.isBlank()) return null;
        boolean aether = grade.contains("auramPresentationAether");
        boolean clean = grade.contains("auramInputCleanV1");
        if (clean && grade.contains("auramGradeV1")) fragment = "#define FLOW_GRADE 1\n" + fragment;
        var match = SCALE.matcher(grade);
        float scale = clean && match.find() ? Float.parseFloat(match.group(1)) : 1;
        return new PostSource(fragment, aether, clean, (clean ? "clean1-" : "v1-")
                + Integer.toHexString(fragment.hashCode()) + (aether ? "-aether" : ""), scale > 0 ? scale : 1);
    }
}
