package sp;
import java.net.URI;
import java.net.http.*;
import java.util.List;
import sp.net.*;
public final class AudiusSmoke {
    public static void main(String[] a) throws Exception {
        AudiusProvider p = new AudiusProvider();
        List<Track> tracks = p.search("lofi");
        System.out.println("results=" + tracks.size());
        if (tracks.isEmpty()) throw new AssertionError("no results");
        Track t = tracks.get(0);
        System.out.println("first=" + t.title() + " / " + t.artist() + " / " + t.durationMs() + "ms");
        URI uri = p.resolve(t);
        System.out.println("stream=" + uri.getHost() + uri.getPath());
        HttpClient c = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();
        HttpResponse<byte[]> r = c.send(HttpRequest.newBuilder(uri).header("Range","bytes=0-1023")
                .timeout(java.time.Duration.ofSeconds(20)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        byte[] b = r.body();
        boolean mp3 = b.length > 2 && (b[0]=='I'&&b[1]=='D'&&b[2]=='3' || (b[0]&255)==255);
        System.out.println("http=" + r.statusCode() + " bytes=" + b.length + " mp3=" + mp3 + " type=" + r.headers().firstValue("Content-Type").orElse("?"));
        if (!mp3) throw new AssertionError("not audio");
        System.out.println("AUDIUS PASS");
    }
}
