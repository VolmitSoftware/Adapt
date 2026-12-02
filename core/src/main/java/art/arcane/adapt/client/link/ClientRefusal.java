package art.arcane.adapt.client.link;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.client.protocol.BuildStamp;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.ClientRequirementMessages;
import art.arcane.volmlib.util.localization.MessageArgs;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Why a modded server disconnects a player: no Adapt mod, another build, other content, or a session that failed. */
public record ClientRefusal(Kind kind, BuildStamp server, BuildStamp client, List<String> namespaces, String reason) {
  public enum Kind {
    MISSING,
    MISMATCH,
    CONTENT,
    LOST
  }

  public ClientRefusal {
    Objects.requireNonNull(kind, "kind");
    Objects.requireNonNull(server, "server");
    namespaces = List.copyOf(namespaces);
    reason = reason == null ? "" : reason;
  }

  public static ClientRefusal missing(BuildStamp server) {
    return new ClientRefusal(Kind.MISSING, server, null, List.of(), "");
  }

  public static ClientRefusal mismatch(BuildStamp server, BuildStamp client) {
    return new ClientRefusal(Kind.MISMATCH, server, client, List.of(), "");
  }

  public static ClientRefusal content(BuildStamp server, BuildStamp client) {
    return new ClientRefusal(Kind.CONTENT, server, client, List.copyOf(server.differingDeclarations(client)), "");
  }

  public static ClientRefusal lost(BuildStamp server, String reason) {
    return new ClientRefusal(Kind.LOST, server, null, List.of(), reason);
  }

  /** The disconnect message in the player's language. */
  public String text(UUID playerId) {
    String url = AdaptConfig.get().getClient().getModUrl();
    MessageArgs.Builder args = MessageArgs.builder();
    switch (kind) {
      case MISSING -> args.trusted("version", server.adaptVersion()).trusted("loader", server.loader())
          .trusted("minecraft", server.minecraftVersion()).trusted("url", url);
      case MISMATCH -> args.trusted("server_version", server.adaptVersion()).trusted("server_build", server.buildId())
          .untrusted("client_version", client.adaptVersion()).untrusted("client_build", client.buildId()).trusted("url", url);
      case CONTENT -> args.untrusted("namespaces", String.join(", ", namespaces));
      case LOST -> args.trusted("reason", reason);
    }
    return AdaptLanguage.text(playerId, switch (kind) {
      case MISSING -> ClientRequirementMessages.MISSING;
      case MISMATCH -> ClientRequirementMessages.MISMATCH;
      case CONTENT -> ClientRequirementMessages.CONTENT;
      case LOST -> ClientRequirementMessages.LOST;
    }, args.build()).trim();
  }
}
