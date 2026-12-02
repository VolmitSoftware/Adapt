package art.arcane.adapt.localization.catalog;

import art.arcane.adapt.localization.AdaptKeys;
import art.arcane.volmlib.util.localization.MessageCatalog;
import art.arcane.volmlib.util.localization.TextKey;

/** Why a Fabric, Forge or NeoForge server disconnected a player whose client lacks the matching Adapt mod. */
public final class ClientRequirementMessages {
  public static final TextKey MISSING = AdaptKeys.text("client.required.missing",
      "This server requires the Adapt mod. Install Adapt {version} for {loader} {minecraft}. {url}");
  public static final TextKey MISMATCH = AdaptKeys.text("client.required.mismatch",
      "Adapt version mismatch. Server: {server_version} build {server_build}. You: {client_version} build {client_build}. {url}");
  public static final TextKey CONTENT = AdaptKeys.text("client.required.content",
      "Adapt content mismatch. Missing or different on your side: {namespaces}.");
  public static final TextKey LOST = AdaptKeys.text("client.required.lost",
      "The Adapt mod stopped answering: {reason}. Reconnect to keep playing.");

  private ClientRequirementMessages() {
  }

  public static void addTo(MessageCatalog.Builder builder) {
    builder.add(MISSING);
    builder.add(MISMATCH);
    builder.add(CONTENT);
    builder.add(LOST);
  }
}
