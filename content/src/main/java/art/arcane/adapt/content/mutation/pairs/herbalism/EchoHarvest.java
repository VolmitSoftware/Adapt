package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismReplant;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Herbalism leading Chronos, second ability: a Harvest &amp; Replant repeats a moment later on the next ripe crop down
 * the row, as Temporal Echo replays a shot, and keeps going while it finds them.
 */
public final class EchoHarvest extends PairAbility<EchoHarvest.Config> {
  public EchoHarvest(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat"));
    requires(HarvestMoon.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().chainByLevel, level), 1);
    statLore(v, Format.duration(getConfig().echoTicks * 50L, 1), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef target = HerbalismParts.replantTarget(e);
    if (target == null) {
      return;
    }
    double dx = target.x() + 0.5D - player.location().x();
    double dz = target.z() + 0.5D - player.location().z();
    int stepX = Math.abs(dx) >= Math.abs(dz) ? (int) Math.signum(dx) : 0;
    int stepZ = stepX == 0 ? (int) Math.signum(dz) : 0;
    if (stepX == 0 && stepZ == 0) {
      return;
    }
    boolean farmed = Mutations.farmedHarvest(target);
    HerbalismG2Parts.afterReplant(player, List.of(new HerbalismG2Parts.Watched(target, target.type())), 1L,
        (List<BlockRef> replanted) -> fire(player, null, target.center(), farmed, new Row(target, stepX, stepZ)));
  }

  @Override
  public Outcome run(BlockUse use) {
    Row row = context(Row.class);
    Adaptation<?> moon = HerbalismParts.parent(HarvestMoon.ID);
    PlayerRef player = use.player();
    if (row == null || moon == null || hoe(player) == null || next(row, row.start()) == null) {
      return Outcome.MISSED;
    }
    HerbalismHarvest harvest = new HerbalismHarvest(moon, HerbalismReplant.MATERIALS, (BlockRef crop) -> false,
        (PlayerRef p, boolean replanted) -> {
        });
    int chain = byLevel(getConfig().chainByLevel, use.level());
    echo(player, harvest, row, row.start(), chain);
    return Outcome.lasting(player, chain * getConfig().echoTicks);
  }

  private void echo(PlayerRef player, HerbalismHarvest harvest, Row row, BlockRef from, int left) {
    BlockRef ahead = next(row, from);
    if (ahead != null) {
      HerbalismFidelity.cue(this, ahead.location().add(0.5D, 0.8D, 0.5D), "echo_swing", FxArgs.builder()
              .integer("ticks", getConfig().echoTicks).build(), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
          (FxEmitter ignored) -> {
          });
    }
    AdaptApi.scheduler().runAt(from.location(), () -> {
      BlockRef next = next(row, from);
      ItemRef hoe = hoe(player);
      if (!player.isOnline() || hoe == null || next == null || !harvest.harvest(player, next, hoe)) {
        return;
      }
      if (left > 1) {
        echo(player, harvest, row, next, left - 1);
      }
    }, getConfig().echoTicks);
  }

  /**
   * The next ripe crop down the row from {@code from}, passing over crops the sweep just replanted, within
   * {@code Config#rowReach} blocks; null where the row ends or holds no ripe crop.
   */
  private @Nullable BlockRef next(Row row, BlockRef from) {
    BlockRef at = from;
    for (int step = 0; step < getConfig().rowReach; step++) {
      at = at.relative(row.stepX(), 0, row.stepZ());
      if (at.state().age() < 0) {
        return null;
      }
      if (HerbalismHarvest.isMature(at)) {
        return Mutations.farmedHarvest(at) ? null : at;
      }
    }
    return null;
  }

  private static @Nullable ItemRef hoe(PlayerRef player) {
    ItemRef main = player.inventory().mainHand();
    if (ItemKinds.isHoe(main)) {
      return main.copy();
    }
    ItemRef off = player.inventory().offHand();
    return ItemKinds.isHoe(off) ? off.copy() : null;
  }

  private record Row(BlockRef start, int stepX, int stepZ) {
  }

  @ConfigDescription("Harvest & Replant repeats on the next ripe crops down the row, one after another.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most crops the echo harvests down the row at levels 1, 2 and 3.", impact = "Higher values clear longer rows per click.")
    int[] chainByLevel = {2, 4, 6};
    @ConfigDoc(value = "Ticks between one echoed harvest and the next.", impact = "Lower values run the echo down the row faster.")
    int echoTicks = 10;
    @ConfigDoc(value = "Most blocks down the row the echo looks for its next ripe crop.", impact = "Higher values let the echo jump longer stretches of replanted crops.")
    int rowReach = 16;
  }
}
