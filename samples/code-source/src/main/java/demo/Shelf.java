package demo;

import java.net.URISyntaxException;
import java.nio.file.Path;

/// A shelf, which finds where it was loaded from by its code source, as an application finds its
/// home.
public final class Shelf {
  private Shelf() {}

  /// The directory or jar this class was loaded from.
  public static Path home() throws URISyntaxException {
    return Path.of(Shelf.class.getProtectionDomain().getCodeSource().getLocation().toURI());
  }

  /// How many items `size` wide fit on a shelf `width` wide; none when they have no size.
  public static int fit(int width, int size) {
    return size > 0 ? width / size : 0;
  }
}
