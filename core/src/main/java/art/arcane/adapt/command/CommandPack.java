package art.arcane.adapt.command;

import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.PackMessages;
import art.arcane.adapt.pack.link.PackDelivery;
import art.arcane.adapt.pack.link.PackOffers;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.util.command.FConst;
import art.arcane.volmlib.util.localization.TextKey;

/** {@code /adapt pack}: sends a player the Adapt resource pack again. */
public final class CommandPack {
  public static final String PERMISSION = "adapt.pack";

  private CommandPack() {
  }

  static void offer(CommandSource sender, PlayerRef player) {
    PackDelivery delivery = PackDelivery.current();
    PackOffers.Result result = delivery == null ? PackOffers.Result.UNAVAILABLE : delivery.request(player);
    String reply = AdaptLanguage.text(reply(result));
    (result == PackOffers.Result.OFFERED ? FConst.success(reply) : FConst.error(reply)).send(sender);
  }

  /** The reply for an offer result. */
  private static TextKey reply(PackOffers.Result result) {
    return switch (result) {
      case OFFERED -> PackMessages.SENT;
      case NO_PACK -> PackMessages.NO_PACK;
      case UNHOSTED -> PackMessages.UNHOSTED;
      case UNAVAILABLE -> PackMessages.UNAVAILABLE;
      case CLIENT_MOD -> PackMessages.CLIENT_MOD;
      case BEDROCK -> PackMessages.BEDROCK;
      case CLIENT_DECLINED -> PackMessages.CLIENT_DECLINED;
    };
  }
}
