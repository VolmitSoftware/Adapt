package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Blocking leading Excavation, first ability: swap hands with the shield raised and the ground ahead rolls out in a
 * wave. Creatures on it are hurt, thrown up and knocked back, and shots in its path are stopped. The wave only shows
 * the ground lifting; no block is ever changed.
 */
public final class GroundSwell extends PairAbility<GroundSwell.Config> {
  private static final Id DIRT = Id.minecraft("dirt");

  private final Map<UUID, Wave> waves = playerState();

  public GroundSwell(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("podzol"));
  }

  @Override
  public void unregister() {
    for (Wave wave : waves.values()) {
      wave.stop();
    }
    waves.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().coneLengthByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  /** The swap key with the shield raised rolls the wave; the swap itself never happens. Turf Ram takes the sneaking press on soft ground. */
  @Handle(priority = EventPriority.HIGH)
  public void swap(PlayerSwapHandItemsEvent e) {
    PlayerRef p = e.player();
    if (e.isCancelled() || getActiveLevel(p) <= 0 || !usable() || !p.isBlocking() || !BlockingShields.held(this, p)
        || TurfRam.claims(p)) {
      return;
    }
    e.setCancelled(true);
    if (readyToFire(p)) {
      fire(p, null, p.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Config c = getConfig();
    int level = use.level();
    Vec3 dir = GuardFx.level(p);
    double length = byLevel(c.coneLengthByLevel, level);
    Wave previous = waves.remove(p.uuid());
    if (previous != null) {
      previous.stop();
    }
    BlockRef below = p.world().blockAt(p.location()).relative(BlockFace.DOWN);
    Id block = below.isSolid() ? below.type() : DIRT;
    Wave wave = new Wave(p.location().position(), dir, length, level);
    waves.put(p.uuid(), wave);
    wave.task = AdaptApi.scheduler().repeatEntity(p, () -> advance(p, wave), 1L, 1L, () -> waves.remove(p.uuid(), wave));
    BlockStateRef state = AdaptApi.platform().host().items().blockState(block);
    GuardFx.cue(this, p.location(), BlockingDeclarations.CUE_GROUND_SWELL, FxArgs.builder().vector("direction", dir)
            .number("length", length).number("spread", c.spread).integer("ticks", c.waveTicks).id("block", block).build(),
        FxPriority.COMBAT, p, (FxEmitter fallback) -> {
          for (int edge = -1; edge <= 1; edge++) {
            Vec3 end = dir.multiply(length).add(side(dir).multiply(edge * length * c.spread));
            fallback.line(Particles.blockCrack(state), end.x(), 0.3D, end.z(), Math.max(4, (int) length * 2));
          }
          fallback.sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 1F, 0.7F).sound(Sounds.BLOCK_GRAVEL_BREAK, 0.8F, 0.6F);
        });
    HudStatus.cooldown(p, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  private static Vec3 side(Vec3 dir) {
    return new Vec3(-dir.z(), 0D, dir.x());
  }

  private void advance(PlayerRef p, Wave wave) {
    Config c = getConfig();
    if (!p.isValid() || p.isDead()) {
      wave.stop();
      return;
    }
    wave.tick++;
    double from = wave.length * (wave.tick - 1) / c.waveTicks;
    double to = wave.length * wave.tick / c.waveTicks;
    Vec3 side = side(wave.dir);
    double reachAlong = (to - from) * 0.5D + c.rowMargin;
    double reachAcross = to * c.spread + c.rowMargin + 1D;
    Vec3 middle = wave.origin.add(wave.dir.multiply((from + to) * 0.5D));
    double halfX = Math.abs(wave.dir.x()) * reachAlong + Math.abs(side.x()) * reachAcross;
    double halfZ = Math.abs(wave.dir.z()) * reachAlong + Math.abs(side.z()) * reachAcross;
    Box box = Box.around(middle.add(0D, c.verticalReach * 0.4D, 0D), halfX, c.verticalReach, halfZ);
    for (EntityRef entity : p.world().entitiesIn(box, (EntityRef candidate) -> !candidate.uuid().equals(p.uuid()))) {
      Vec3 rel = entity.location().position().subtract(wave.origin);
      double along = rel.dot(wave.dir);
      if (along < from - c.rowMargin || along > to + c.rowMargin || Math.abs(rel.dot(side)) > 1D + Math.max(0D, along) * c.spread) {
        continue;
      }
      if (entity instanceof LivingRef target) {
        if (wave.struck.size() < c.maxTargets && !target.isDead() && target.isValid() && strikable(p, target)
            && wave.struck.add(target.uuid())) {
          strike(p, target, rel, wave);
        }
      } else if (entity instanceof ProjectileRef shot && shot.isValid() && !p.uuid().equals(shot.shooterId())) {
        shot.remove();
      }
    }
    if (wave.tick >= c.waveTicks) {
      wave.stop();
      waves.remove(p.uuid(), wave);
    }
  }

  private void strike(PlayerRef p, LivingRef target, Vec3 rel, Wave wave) {
    Config c = getConfig();
    boolean player = target instanceof PlayerRef;
    double damage = byLevel(c.damageByLevel, wave.level) * (player ? c.playerDamageShare : 1D);
    AbilityDamage.deal(target, damage, p);
    if (!TargetRules.isBoss(target)) {
      EarthShove.shove(target, rel.lengthSquared() > 1.0E-4D ? rel : wave.dir, c.knockbackBlocks * c.knockSpeedPerBlock,
          c.launchSpeed);
    }
  }

  private boolean strikable(PlayerRef p, LivingRef target) {
    return TargetRules.harmable(this, p, target) && !isProtectedFriendly(p, target)
        && (target instanceof PlayerRef || !TargetRules.claimed(target));
  }

  private static final class Wave {
    private final Vec3 origin;
    private final Vec3 dir;
    private final double length;
    private final int level;
    private final Set<UUID> struck = new HashSet<>();
    private int tick;
    private TaskHandle task;

    private Wave(Vec3 origin, Vec3 dir, double length, int level) {
      this.origin = origin;
      this.dir = dir;
      this.length = length;
      this.level = level;
    }

    private void stop() {
      TaskHandle running = task;
      if (running != null) {
        running.cancel();
      }
    }
  }

  @ConfigDescription("Swap hands with the shield raised to roll a wave of ground ahead that hurts, throws and knocks back creatures and stops shots.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the wave rolls at levels 1, 2 and 3, in blocks.", impact = "Higher values reach creatures farther away.")
    double[] coneLengthByLevel = {7D, 9D, 11D};
    @ConfigDoc(value = "Damage to each creature on the wave at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damageByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Share of the damage a player takes.", impact = "Lower values make the wave gentler on players.")
    double playerDamageShare = 0.5D;
    @ConfigDoc(value = "Ticks the wave takes to roll its full length.", impact = "Higher values make a slower wave that is easier to jump.")
    int waveTicks = 20;
    @ConfigDoc(value = "Sideways growth of the cone per block of length.", impact = "Higher values widen the wave.")
    double spread = 0.45D;
    @ConfigDoc(value = "Blocks a creature is knocked back.", impact = "Higher values throw creatures farther.")
    double knockbackBlocks = 3D;
    @ConfigDoc(value = "Shove speed per block of knockback.", impact = "Higher values shove harder.")
    double knockSpeedPerBlock = 0.3D;
    @ConfigDoc(value = "Upward speed given to a creature on the wave.", impact = "Higher values throw creatures higher.")
    double launchSpeed = 0.55D;
    @ConfigDoc(value = "Blocks above and below the wave a creature is still caught.", impact = "Higher values catch creatures on slopes.")
    double verticalReach = 2.5D;
    @ConfigDoc(value = "Blocks each row of the wave reaches beyond its edge, so thin creatures are not skipped.", impact = "Higher values forgive near misses.")
    double rowMargin = 0.6D;
    @ConfigDoc(value = "Most creatures one wave strikes.", impact = "Lower values cap work in large crowds.")
    int maxTargets = 24;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
