package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Ranged leading Pickaxe, third ability: drawing a bow underground outlines, as Quarry Sense does, the ore along the
 * line you aim.
 */
public final class SightedOre extends PairAbility<SightedOre.Config> {
  public SightedOre(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spyglass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (!e.startsItemUse() || !ShotFilter.launcher(getConfig().launchers, e.item()) || getActiveLevel(player) <= 0
        || !underground(player)) {
      return;
    }
    fire(player, null, player.eyeLocation(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc eye = player.eyeLocation();
    Vec3 aim = eye.direction().normalize();
    WorldRef world = eye.world();
    int reach = (int) Math.round(byLevel(getConfig().reachByLevel, use.level()));
    Set<BlockPos> seen = new HashSet<>();
    int shown = 0;
    for (int step = 1; step <= reach && shown < getConfig().maxOutlines; step++) {
      BlockPos center = eye.position().add(aim.multiply(step)).toBlockPos();
      for (int dx = -1; dx <= 1; dx++) {
        for (int dy = -1; dy <= 1; dy++) {
          for (int dz = -1; dz <= 1; dz++) {
            BlockPos pos = new BlockPos(center.x() + dx, center.y() + dy, center.z() + dz);
            if (!seen.add(pos)) {
              continue;
            }
            BlockRef block = world.blockAt(pos);
            Id type = block.type();
            if (type.path().endsWith("_ore") && shown < getConfig().maxOutlines) {
              PickaxeQuarrySense.showOre(this, player, block.location(), type, PickaxeQuarrySense.oreColor(type),
                  getConfig().outlineTicks);
              shown++;
            }
          }
        }
      }
    }
    return shown > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static boolean underground(PlayerRef player) {
    Loc eye = player.eyeLocation();
    return eye.world().highestBlockY(eye.blockX(), eye.blockZ()) > eye.blockY();
  }

  @ConfigDescription("Drawing a bow underground outlines the ore along the line you aim.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = "Blocks along the aim that are searched at levels 1, 2 and 3.", impact = "Higher values reveal ore farther along the aim.")
    double[] reachByLevel = {12D, 18D, 24D};
    @ConfigDoc(value = "Ticks an outline stays.", impact = "Higher values keep the outlines up longer.")
    int outlineTicks = 60;
    @ConfigDoc(value = "Most ore outlines one draw shows.", impact = "Higher values show more ore in rich veins.")
    int maxOutlines = 24;

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 1_000L, 1_000L};
    }
  }
}
