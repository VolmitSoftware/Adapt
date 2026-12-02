package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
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
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Kinetics leading Herbalism, first ability: a smash on soil grows the crops around it and sows the empty farmland. */
public final class SeedingSmash extends PairAbility<SeedingSmash.Config> {
  private static final Id CUE_BLOOM = Id.adapt("kinetics/seeding_smash");
  private static final Id CUE_SPROUT = Id.adapt("kinetics/seeding_sprout");
  private static final int RING_TICKS = 2;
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
    if (ShockPort.current().available()) {
      ShockPort.current().shock(ground.center().add(0D, 1D, 0D), new ShockSpec(radius, 0.0D, radius * RING_TICKS, p));
      return ripple(p, ground, radius, stages) ? Outcome.INSTANT : Outcome.MISSED;
    }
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
    cue(ground.center().add(0D, 1D, 0D), KineticsKit.cue(CUE_BLOOM, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
      MotionRigs.gust(this, ground.center().add(0D, 0.5D, 0D), 0.5D, Math.max(1.5D, radius), 11, Rgb.of(0x8FD16A), FxKind.AESTHETIC, p);
      fx.particle(Particles.HAPPY_VILLAGER, 6, 0, 0.3D, 0, radius * 0.4D, 0D);
    });
    return Outcome.INSTANT;
  }

  private boolean ripple(PlayerRef p, BlockRef ground, int radius, int stages) {
    boolean any = false;
    for (int ring = 0; ring <= radius; ring++) {
      List<BlockRef> soils = new ArrayList<>();
      for (int dx = -ring; dx <= ring; dx++) {
        for (int dz = -ring; dz <= ring; dz++) {
          int distance = (int) Math.round(Math.sqrt((dx * dx) + (dz * dz)));
          if (distance != ring) {
            continue;
          }
          for (int dy = -1; dy <= 1; dy++) {
            BlockRef soil = ground.relative(dx, dy, dz);
            if (canBlockPlace(p, soil.relative(0, 1, 0).location())) {
              soils.add(soil);
            }
          }
        }
      }
      if (soils.isEmpty()) {
        continue;
      }
      any = true;
      AdaptApi.scheduler().runAt(ground.location(), () -> {
        for (BlockRef soil : soils) {
          BlockRef crop = soil.relative(0, 1, 0);
          if ((!Mutations.farmedHarvest(crop) && HerbalismSowing.grow(crop, stages)) || HerbalismSowing.sow(p, soil)) {
            cue(crop.center(), KineticsKit.cue(CUE_SPROUT, this), FxPriority.TRAIL, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
          }
        }
      }, Math.max(1L, (long) ring * RING_TICKS));
    }
    return any;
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
