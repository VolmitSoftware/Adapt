package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ExcavationGraveDigger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading TragOul, first ability: a grave you dig up rises on your side, turning on the hostiles around it
 * instead of you, while you are under your limit of risen dead. It crumbles after a while. The servant is a plain
 * grave mob that never targets you, since Skeletal Servant's own servants come from its summon.
 */
public final class RisenGraves extends PairAbility<RisenGraves.Config> {
  /** Grave soil stained with old blood: Tragoul's blood worked into Excavation's flint. */
  static final Rgb CRUST = mix(SkillMaterial.TRAGOUL_BLOOD, SkillMaterial.EXCAVATION_FLINT, 0.5D);
  /** Ticks a servant takes to climb out of the ground, and to sink back in. */
  static final int CLIMB_TICKS = 16;
  static final int SINK_TICKS = 10;
  static final double SINK_STEP = 0.15D;
  private static final Id COARSE_DIRT = Id.minecraft("coarse_dirt");
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Id BONE = Id.minecraft("bone");
  private final Map<UUID, Set<UUID>> risen = new ConcurrentHashMap<>();
  private final Map<UUID, Long> graveReady = new ConcurrentHashMap<>();

  public RisenGraves(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wither_rose"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().lastsTicksByLevel, level) * 50D, 0), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || Mutations.farmed(e.block()) || !Graves.rolls(e, getConfig().graveChance)) {
      return;
    }
    long now = System.currentTimeMillis();
    if (graveReady.getOrDefault(player.uuid(), 0L) <= now && alive(player.uuid()) < getConfig().maxRisen) {
      graveReady.put(player.uuid(), now + getConfig().graveCooldownMillis);
      HudStatus.cooldown(player, this, getConfig().graveCooldownMillis);
      fire(player, null, e.block().location(), false, e.block());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    UUID digger = Graves.digger(e.entity());
    if (digger != null && e.target() != null && risen.getOrDefault(digger, Set.of()).contains(e.entity().uuid())
        && (e.target().uuid().equals(digger) || !Digging.hostile(e.target()))) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    long now = System.currentTimeMillis();
    graveReady.values().removeIf((Long until) -> until <= now);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef dug = context(BlockRef.class);
    PlayerRef player = use.player();
    if (dug == null) {
      return Outcome.MISSED;
    }
    EntityRef servant = Graves.raise(this, player, dug.location().add(0D, -1D, 0D), false);
    if (servant == null) {
      return Outcome.MISSED;
    }
    risen.computeIfAbsent(player.uuid(), (UUID id) -> ConcurrentHashMap.newKeySet()).add(servant.uuid());
    ExcavationGraveDigger.rise(servant, null);
    ExcavationFidelity.layer(servant, "soil_crust", 0, CRUST, byLevel(getConfig().lastsTicksByLevel, use.level()));
    Loc surface = dug.location().add(0.5D, 0D, 0.5D);
    ExcavationFidelity.cue(this, surface, "grave_rise", FxArgs.builder().flag("bone", true).build(), FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          BlockStateRef soil = AdaptApi.platform().host().items().blockState(COARSE_DIRT);
          if (soil != null) {
            fx.particle(Particles.blockCrack(soil), 10, 0, 0.2D, 0, 0.3D, 0.05D);
          }
          fx.particle(Particles.itemCrack(AdaptApi.platform().host().items().create(BONE, 1)), 3, 0, 0.3D, 0, 0.2D, 0.05D);
        });
    climb(servant, () -> {
      LivingRef prey = nearestHostile(servant);
      if (prey != null && servant instanceof MobRef mob) {
        mob.setTarget(prey);
      }
    });
    AdaptApi.scheduler().runEntity(servant, () -> {
      risen.getOrDefault(player.uuid(), Set.of()).remove(servant.uuid());
      if (servant.isValid()) {
        sink(player, servant);
      }
    }, CLIMB_TICKS + byLevel(getConfig().lastsTicksByLevel, use.level()));
    return Outcome.INSTANT;
  }

  /**
   * Holds {@code servant} still, unhurt and quiet while it climbs a block up out of the ground over
   * {@link #CLIMB_TICKS}, then lets it loose and runs {@code risen}.
   */
  private static void climb(EntityRef servant, Runnable risen) {
    still(servant, true);
    Loc start = servant.location();
    for (int tick = 1; tick <= CLIMB_TICKS; tick++) {
      double up = climbHeight(tick);
      boolean last = tick == CLIMB_TICKS;
      AdaptApi.scheduler().runEntity(servant, () -> {
        if (!servant.isValid()) {
          return;
        }
        servant.teleport(start.add(0D, up, 0D).withRotation(servant.location().yaw(), servant.location().pitch()),
            TeleportCause.PLUGIN);
        if (last) {
          still(servant, false);
          risen.run();
        }
      }, tick);
    }
  }

  /** Blocks a climbing servant has risen {@code tick} ticks in: a sixteenth of a block a tick, a full block at the end. */
  static double climbHeight(int tick) {
    return Math.max(0, Math.min(CLIMB_TICKS, tick)) / (double) CLIMB_TICKS;
  }

  /** The servant sinks back into the soil over {@link #SINK_TICKS}, unhurt and quiet, then is gone. */
  private void sink(PlayerRef player, EntityRef servant) {
    still(servant, true);
    Loc start = servant.location();
    BlockStateRef soil = AdaptApi.platform().host().items().blockState(DIRT);
    ExcavationFidelity.cue(this, start, "grave_return", FxArgs.builder().number("height", servant.height()).build(),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          if (soil != null) {
            fx.particle(Particles.blockCrack(soil), 8, 0, 0.3D, 0, 0.3D, 0.02D);
          }
        });
    for (int tick = 1; tick <= SINK_TICKS; tick++) {
      double down = SINK_STEP * tick;
      boolean last = tick == SINK_TICKS;
      AdaptApi.scheduler().runEntity(servant, () -> {
        if (!servant.isValid()) {
          return;
        }
        if (last) {
          servant.remove();
          return;
        }
        servant.teleport(start.add(0D, -down, 0D), TeleportCause.PLUGIN);
      }, tick);
    }
  }

  /** Freezes or frees a servant moving through the ground: no gravity, no hurt, no sound and no mind while held. */
  private static void still(EntityRef servant, boolean held) {
    servant.setGravity(!held);
    servant.setInvulnerable(held);
    servant.setSilent(held);
    if (servant instanceof MobRef mob) {
      mob.setAware(!held);
    }
  }

  /** {@code share} of the way from {@code from} to {@code to}, per channel. */
  static Rgb mix(Rgb from, Rgb to, double share) {
    int a = from.packed();
    int b = to.packed();
    int red = (int) Math.round(((a >> 16) & 0xFF) + ((((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * share));
    int green = (int) Math.round(((a >> 8) & 0xFF) + ((((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * share));
    int blue = (int) Math.round((a & 0xFF) + (((b & 0xFF) - (a & 0xFF)) * share));
    return Rgb.of((red << 16) | (green << 8) | blue);
  }

  private int alive(UUID player) {
    Set<UUID> mine = risen.get(player);
    return mine == null ? 0 : mine.size();
  }

  private LivingRef nearestHostile(EntityRef servant) {
    double radius = getConfig().huntRadius;
    LivingRef best = null;
    double bestDistance = radius * radius;
    for (EntityRef entity : servant.world().nearbyEntities(servant.location().position(), radius, radius, radius)) {
      if (entity instanceof LivingRef living && !living.uuid().equals(servant.uuid()) && Digging.hostile(living)
          && Graves.digger(living) == null) {
        double distance = living.location().distanceSquared(servant.location());
        if (distance <= bestDistance) {
          best = living;
          bestDistance = distance;
        }
      }
    }
    return best;
  }

  @ConfigDescription("Graves you dig rise on your side and crumble after a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance an earthen shovel dig opens a grave.", impact = "Higher values raise more of the dead.")
    double graveChance = 0.03D;
    @ConfigDoc(value = "Milliseconds between graves for one player.", impact = "Higher values space graves out.")
    long graveCooldownMillis = 20_000L;
    @ConfigDoc(value = "Ticks a risen grave mob stays before it crumbles at levels 1, 2 and 3.", impact = "Higher values keep it fighting longer.")
    int[] lastsTicksByLevel = {1200, 1800, 2400};
    @ConfigDoc(value = "Most risen grave mobs one player can have at once.", impact = "Higher values allow a bigger escort.")
    int maxRisen = 2;
    @ConfigDoc(value = "Blocks around the grave a risen mob looks for prey.", impact = "Higher values send it after farther hostiles.")
    double huntRadius = 12D;
  }
}
