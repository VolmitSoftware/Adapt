package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArchaeologist;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Ranged leading Discovery, third ability: an arrow that lands in sand, gravel or soft earth brushes out the nearest
 * suspicious sand or gravel around it, the find rolled as Archaeologist rolls its bonus finds, and Fetch Shot brings it
 * to you. The block's own buried item stays out of reach of the server, so the roll stands in for it.
 */
public final class BrushShot extends PairAbility<BrushShot.Config> {
  private static final Map<Id, Id> BRUSHED = Map.of(Id.minecraft("suspicious_sand"), Id.minecraft("sand"),
      Id.minecraft("suspicious_gravel"), Id.minecraft("gravel"));
  private static final Set<String> SOFT = Set.of("sand", "red_sand", "gravel", "suspicious_sand", "suspicious_gravel",
      "dirt", "coarse_dirt", "mud", "clay", "packed_mud");

  public BrushShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brush"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(getConfig().rareChance, 0), 1);
    statLore(v, byLevel(getConfig().searchRadiusByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = ArrowShots.blockArcher(e, getConfig().projectiles);
    if (player == null || !SOFT.contains(e.hitBlock().type().path()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.hitBlock().center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    BlockRef block = nearestBuried(player, e.hitBlock(), byLevel(getConfig().searchRadiusByLevel, use.level()));
    if (block == null) {
      return Outcome.MISSED;
    }
    Id buried = block.type();
    block.setType(BRUSHED.get(buried), true);
    ItemRef find = DiscoveryArchaeologist.rollReward(ThreadLocalRandom.current().nextDouble() < getConfig().rareChance);
    ArrowShots.flyHome(find, block.center(), player);
    for (ItemRef leftover : player.inventory().addItem(find)) {
      player.world().dropItemNaturally(player.location().position(), leftover);
    }
    cue(block.center().add(0D, 0.5D, 0D), new FxCue(RangedPairCues.BRUSH_SHOT, FxArgs.builder().id("block", buried).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter.burst(Particles.blockCrack(block.state()), 8, 0.3D)
            .sound(brushDone(buried), 0.7F, 1.0F));
    return Outcome.INSTANT;
  }

  /** The sound of {@code buried} giving up its find: suspicious gravel's own break, else suspicious sand's. */
  static Id brushDone(Id buried) {
    return Id.minecraft(buried.path().contains("gravel") ? "block.suspicious_gravel.break" : "block.suspicious_sand.break");
  }

  /** The closest natural suspicious sand or gravel within {@code radius} of {@code hit} the player may break, or null. */
  private @Nullable BlockRef nearestBuried(PlayerRef player, BlockRef hit, int radius) {
    BlockRef nearest = null;
    int best = Integer.MAX_VALUE;
    for (int dx = -radius; dx <= radius; dx++) {
      for (int dy = -radius; dy <= radius; dy++) {
        for (int dz = -radius; dz <= radius; dz++) {
          int distance = (dx * dx) + (dy * dy) + (dz * dz);
          if (distance >= best) {
            continue;
          }
          BlockRef block = hit.relative(dx, dy, dz);
          if (BRUSHED.containsKey(block.type()) && !Mutations.farmed(block) && canBlockBreak(player, block.location())) {
            nearest = block;
            best = distance;
          }
        }
      }
    }
    return nearest;
  }

  @ConfigDescription("An arrow into sand, gravel or soft earth brushes out the nearest suspicious block around it and brings you the find.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Chance the find is one of Archaeologist's rare rewards.", impact = "Higher values turn up rare finds more often.")
    double rareChance = 0.15D;
    @ConfigDoc(value = "Blocks around the arrow searched for suspicious sand or gravel at levels 1, 2 and 3.", impact = "Higher values find buried blocks farther from where the arrow lands.")
    int[] searchRadiusByLevel = {3, 4, 5};

    public Config() {
      cooldownMillisByLevel = new long[]{7500L, 5000L, 3000L};
    }
  }
}
