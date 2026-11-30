package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Set;

/** Kinetics leading Herbalism, first ability: a smash on soil grows the crops around it and sows the empty farmland. */
public final class SeedingSmash extends PairAbility<SeedingSmash.Config> {
  private static final Set<String> SOIL = Set.of("grass_block", "dirt", "coarse_dirt", "rooted_dirt", "farmland",
      "podzol", "mud");

  public SeedingSmash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("beetroot_seeds"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().stagesByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p == null || getActiveLevel(p) <= 0) {
      return;
    }
    BlockRef ground = KineticsKit.ground(p);
    if (ground.type().isMinecraft() && SOIL.contains(ground.type().path())) {
      fire(p, null, ground.center(), false, ground);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef ground = context(BlockRef.class);
    if (ground == null) {
      return Outcome.MISSED;
    }
    PlayerRef p = use.player();
    int radius = byLevel(getConfig().radiusByLevel, use.level());
    int stages = byLevel(getConfig().stagesByLevel, use.level());
    int changed = 0;
    for (int dx = -radius; dx <= radius; dx++) {
      for (int dz = -radius; dz <= radius; dz++) {
        if ((dx * dx) + (dz * dz) > radius * radius) {
          continue;
        }
        for (int dy = -1; dy <= 1; dy++) {
          BlockRef soil = ground.relative(dx, dy, dz);
          BlockRef crop = soil.relative(0, 1, 0);
          if (!canBlockPlace(p, crop.location())) {
            continue;
          }
          if (!Mutations.farmedHarvest(crop) && HerbalismSowing.grow(crop, stages)) {
            changed++;
          } else if (HerbalismSowing.sow(p, soil)) {
            changed++;
          }
        }
      }
    }
    if (changed <= 0) {
      return Outcome.MISSED;
    }
    fx(ground.center().add(0D, 1D, 0D), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p)
        .ring(Particles.HAPPY_VILLAGER, radius, Math.min(24, 8 + (radius * 2)), 0.2D);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A mace smash on grass, dirt or farmland grows the crops around it and sows the empty farmland.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the bloom at levels 1, 2 and 3, in blocks.", impact = "Higher values tend a wider ring, at more cost per smash.")
    int[] radiusByLevel = {3, 4, 6};
    @ConfigDoc(value = "Growth stages each crop gains at levels 1, 2 and 3.", impact = "Higher values ripen crops sooner.")
    int[] stagesByLevel = {1, 1, 2};

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 8_000L, 8_000L};
    }
  }
}
