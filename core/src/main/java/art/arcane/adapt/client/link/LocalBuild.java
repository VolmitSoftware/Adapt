package art.arcane.adapt.client.link;

import art.arcane.adapt.client.protocol.BuildStamp;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/** This jar's {@link BuildStamp}. The build id is written into mod jars at build time; anything else reads {@link #DEV}. */
public final class LocalBuild {
  public static final String RESOURCE = "art/arcane/adapt/build.id";
  public static final String DEV = "dev";
  private static final String ID = readId();

  private LocalBuild() {
  }

  public static String id() {
    return ID;
  }

  public static BuildStamp stamp(String adaptVersion, String loader, String minecraftVersion) {
    return new BuildStamp(adaptVersion, ID, loader, minecraftVersion, DeclarationFingerprint.current().namespaces());
  }

  private static String readId() {
    try (InputStream in = LocalBuild.class.getClassLoader().getResourceAsStream(RESOURCE)) {
      if (in == null) {
        return DEV;
      }
      String id = new String(in.readAllBytes(), StandardCharsets.US_ASCII).trim();
      return id.isEmpty() ? DEV : id;
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }
}
