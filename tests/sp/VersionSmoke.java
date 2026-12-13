package sp;
public final class VersionSmoke {
    public static void main(String[] a) {
        check(Updater.newer("0.4.2", "0.4.1"));
        check(Updater.newer("0.5.0", "0.4.9"));
        check(Updater.newer("1.0", "0.9.9"));
        check(!Updater.newer("0.4.1", "0.4.1"));
        check(!Updater.newer("0.4.0", "0.4.1"));
        check(Updater.newer("0.4.10", "0.4.9"));
        System.out.println("VERSION PASS");
    }
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
}
