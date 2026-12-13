package sp;
import java.util.List;
public final class LyricsSmoke {
    public static void main(String[] a) {
        List<Lyrics.Line> lines = Lyrics.parse("[00:12.34]第一行\n[00:15.00][00:20.50]重复行\n[bad]\n\n[01:02.10]尾行");
        System.out.println("lines=" + lines.size() + " first=" + lines.get(0).ms() + ":" + lines.get(0).text());
        if (lines.size() != 4) throw new AssertionError("parse count");
        if (lines.get(0).ms() != 12340) throw new AssertionError("ms");
        if (!lines.get(1).text().equals("重复行") || lines.get(1).ms() != 15000 || lines.get(2).ms() != 20500) throw new AssertionError("multi stamp");
        if (lines.get(3).ms() != 62100) throw new AssertionError("last");
        System.out.println("LYRICS PASS");
    }
}
