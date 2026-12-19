package art.arcane.auramflow.display;

public record PostSource(String fragment, boolean aether, String revision) {
    public interface Provider {
        String auramflow$presentation();
    }

    public static PostSource resolve(Provider pack, String grade) {
        if (!grade.contains("auramPresentationV1")) return null;
        String fragment = pack.auramflow$presentation();
        if (fragment == null || fragment.isBlank()) return null;
        boolean aether = grade.contains("auramPresentationAether");
        return new PostSource(fragment, aether, "v1-" + Integer.toHexString(fragment.hashCode()) + (aether ? "-aether" : ""));
    }
}
