package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Axes leading Architect, third ability: a tree Timberfall fells beside a drop or over water lays its logs across the
 * gap in the direction it falls, away from you. Each bridge block takes one of the felled logs from your inventory, and
 * the bridge counts as your placements, so Wrecking Throw picks it up.
 */
public final class FelledBridge extends PairAbility<FelledBridge.Config> {
  public FelledBridge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().lengthByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef origin = e.block();
    if (e.protectionProbe() || !Timberfall.fells(origin) || !AxeFelling.isWood(origin.type())
        || !ItemKinds.isAxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0) {
      return;
    }
    int[] step = direction(player, origin);
    if (!gap(origin.relative(step[0], -1, step[1]))) {
      return;
    }
    fire(player, null, origin.location(), false, new Felled(origin, origin.type(), step[0], step[1]));
  }

  @Override
  public Outcome run(BlockUse use) {
    Felled felled = context(Felled.class);
    if (felled == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int length = byLevel(getConfig().lengthByLevel, use.level());
    if (!AdaptApi.scheduler().runEntity(player, () -> lay(player, felled, length), getConfig().delayTicks)) {
      return Outcome.MISSED;
    }
    return Outcome.INSTANT;
  }

  private void lay(PlayerRef player, Felled felled, int length) {
    if (!player.isOnline()) {
      return;
    }
    int laid = 0;
    for (int i = 1; i <= length; i++) {
      BlockRef spot = felled.stump().relative(felled.dx() * i, -1, felled.dz() * i);
      if (!gap(spot) || !canBlockPlace(player, spot.location()) || player.inventory().removeItem(felled.log(), 1) <= 0) {
        break;
      }
      spot.setType(felled.log(), true);
      Placements.record(player, spot);
      laid++;
    }
    if (laid > 0) {
      fx(felled.stump().center(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
          .burst(Particles.CLOUD, 8, 0.6D)
          .sound(Sounds.BLOCK_WOOD_PLACE, 0.9F, 0.8F);
    }
  }

  /** Whether {@code block} is air or water the bridge can span. */
  static boolean gap(BlockRef block) {
    return block.isAir() || block.isLiquid();
  }

  /** The block step the tree falls along: away from the player, on the stronger horizontal axis. */
  static int[] direction(PlayerRef player, BlockRef stump) {
    Vec3 away = stump.center().position().subtract(player.location().position());
    if (Math.abs(away.x()) >= Math.abs(away.z())) {
      return new int[]{away.x() >= 0D ? 1 : -1, 0};
    }
    return new int[]{0, away.z() >= 0D ? 1 : -1};
  }

  private record Felled(BlockRef stump, Id log, int dx, int dz) {
  }

  @ConfigDescription("A tree Timberfall fells beside a drop or over water lays its logs across the gap as a bridge.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest bridge in blocks at levels 1, 2 and 3.", impact = "Higher values span wider gaps.")
    int[] lengthByLevel = {6, 9, 12};
    @ConfigDoc(value = "Ticks after the fell before the bridge is laid, once the logs are in.", impact = "Raise it if logs arrive late.")
    int delayTicks = 3;
  }
}
