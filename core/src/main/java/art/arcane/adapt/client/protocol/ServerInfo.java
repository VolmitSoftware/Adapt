package art.arcane.adapt.client.protocol;

import java.util.Objects;

/** {@code capabilityMask} is what the server supports; the negotiated mask is its intersection with the client's. */
public record ServerInfo(ServerTier tier, BuildStamp build, int capabilityMask) {
  public ServerInfo {
    Objects.requireNonNull(tier, "tier");
    Objects.requireNonNull(build, "build");
  }

  public String platform() {
    return build.loader();
  }

  public String minecraftVersion() {
    return build.minecraftVersion();
  }
}
