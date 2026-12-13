package sp.net;

import java.io.IOException;
import java.net.URI;
import java.util.List;

/** Blocking network operations: call search/resolve from a worker, never the game thread. */
public interface MusicProvider {
    String id();
    String label();
    List<Track> search(String query) throws IOException;
    /** Returns an official HTTPS audio URI, or an actionable Chinese error. */
    URI resolve(Track track) throws IOException;
}
