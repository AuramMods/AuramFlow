package art.arcane.auramflow.display;

public record PostSource(String fragment, boolean aether, boolean clean, String revision) {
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
        return new PostSource(fragment, aether, clean, (clean ? "clean1-" : "v1-")
                + Integer.toHexString(fragment.hashCode()) + (aether ? "-aether" : ""));
    }
}
