package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthAura;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Chronos, first ability: while the owner's Growth Aura or Wildgrowth runs, time runs thick inside
 * it. Hostile mobs there are slowed, land fewer melee hits and their shots crawl; players where PvP is allowed get a
 * light slow only.
 */
public final class SapClock extends PairAbility<SapClock.Config> {
  static final String CUE = "sap_clock";
  static final String SHOT_CUE = "sap_clock_shot";
  static final String SLOT = "sap-clock";
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final ParticleSpec DRIPPING_HONEY = ParticleSpec.of(Id.minecraft("dripping_honey"));
  private static final ParticleSpec FALLING_SPORE = ParticleSpec.of(Id.minecraft("falling_spore_blossom"));
  private static final Id HIVE_DRIP = Id.minecraft("block.beehive.drip");

  private final Map<UUID, Slowed> slowed = new ConcurrentHashMap<>();
  private final Map<UUID, Long> scaledShots = new ConcurrentHashMap<>();

  public SapClock(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honeycomb"));
    requires(HerbalismGrowthAura.ID);
    setInterval(1000);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().attackSlowByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().projectileScaleByLevel, level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    slowed.clear();
    scaledShots.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().millis();
    slowed.values().removeIf((Slowed slow) -> slow.until < now);
    scaledShots.values().removeIf((Long at) -> now - at > getConfig().shotMemoryMillis);
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null && getActiveLevel(player) > 0) {
        withPlayerThread(player, () -> sweep(player));
      }
    }
  }

  private void sweep(PlayerRef player) {
    HerbalismGrowthPulses.Aura aura = HerbalismGrowthPulses.aura(player);
    if (aura != null) {
      fire(player, null, aura.center(), false, aura);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    HerbalismGrowthPulses.Aura aura = context(HerbalismGrowthPulses.Aura.class);
    if (aura == null || aura.radius() <= 0D) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    Config config = getConfig();
    int level = use.level();
    Loc center = aura.center();
    double radius = aura.radius();
    long until = AdaptApi.clock().millis() + config.effectTicks * 50L;
    int touched = 0;
    for (EntityRef nearby : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (!nearby.location().sameWorld(center) || nearby.location().distanceSquared(center) > radius * radius
          || nearby.uuid().equals(owner.uuid())) {
        continue;
      }
      if (nearby instanceof ProjectileRef shot) {
        slowShot(owner, shot);
      } else if (nearby instanceof PlayerRef other) {
        touched += slowPlayer(owner, other, level) ? 1 : 0;
      } else if (nearby instanceof LivingRef living && hostile(owner, living)) {
        slowMob(owner, living, level, until);
        touched++;
      }
    }
    if (touched > 0) {
      addStat(owner, "herbalism.sap-clock.slowed", touched);
    }
    return Outcome.QUIET;
  }

  private boolean hostile(PlayerRef owner, LivingRef living) {
    return (living.has(EntityTrait.ENEMY) || living.has(EntityTrait.MONSTER)) && living.isValid() && !living.isDead()
        && !Minions.isMinion(living) && TargetRules.harmable(this, owner, living);
  }

  private void slowMob(PlayerRef owner, LivingRef mob, int level, long until) {
    Config config = getConfig();
    boolean boss = TargetRules.isBoss(mob);
    int amplifier = byLevel(config.slowAmpByLevel, level);
    double attackSlow = byLevel(config.attackSlowByLevel, level);
    double shotScale = byLevel(config.projectileScaleByLevel, level);
    if (boss) {
      amplifier = (int) Math.floor(amplifier * config.bossScale);
      attackSlow *= config.bossScale;
      shotScale = 1D - (1D - shotScale) * config.bossScale;
    }
    mob.addEffect(EffectInstance.of(SLOWNESS, config.effectTicks, amplifier).withParticles(false));
    Slowed before = slowed.get(mob.uuid());
    boolean entered = before == null;
    Slowed now = new Slowed(owner.uuid(), attackSlow, shotScale, until, entered ? 1D : before.credit);
    slowed.put(mob.uuid(), now);
    FxArgs args = FxArgs.builder().flag("entered", entered).number("height", mob.height()).build();
    HerbalismFidelity.cue(this, mob, CUE, args, FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> {
          fallback.particle(DRIPPING_HONEY, 1, 0D, mob.height() * 0.8D, 0D, 0.2D, 0D);
          if (entered) {
            fallback.sound(HIVE_DRIP, 0.4F, 0.9F);
          }
        });
  }

  /** The light version: Slowness I and slower swings, only where the owner may harm that player. */
  private boolean slowPlayer(PlayerRef owner, PlayerRef other, int level) {
    if (!TargetRules.harmable(this, owner, other)) {
      return false;
    }
    Config config = getConfig();
    other.addEffect(EffectInstance.of(SLOWNESS, config.effectTicks, 0).withParticles(false));
    AdaptAttributeService.get().applyTimed(other, getId().toString(), SLOT, Attributes.ATTACK_SPEED,
        -byLevel(config.pvpAttackSlowByLevel, level), AttributeOperation.ADD_MULTIPLIED_BASE, config.effectTicks);
    return true;
  }

  /** A hostile mob's shot inside the aura flies at the shooter's scale, once per shot. */
  private void slowShot(PlayerRef owner, ProjectileRef shot) {
    if (scaledShots.containsKey(shot.uuid()) || shot.isDead() || !shot.isValid()) {
      return;
    }
    EntityRef shooter = shot.shooter();
    Slowed slow = shooter == null ? null : slowed.get(shooter.uuid());
    double scale;
    if (slow != null) {
      scale = slow.shotScale;
    } else if (shooter instanceof LivingRef living && !(living instanceof PlayerRef) && hostile(owner, living)) {
      int level = getActiveLevel(owner);
      scale = TargetRules.isBoss(living)
          ? 1D - (1D - byLevel(getConfig().projectileScaleByLevel, level)) * getConfig().bossScale
          : byLevel(getConfig().projectileScaleByLevel, level);
    } else {
      return;
    }
    scale(owner, shot, scale);
  }

  private void scale(PlayerRef owner, ProjectileRef shot, double scale) {
    if (scaledShots.putIfAbsent(shot.uuid(), AdaptApi.clock().millis()) != null) {
      return;
    }
    shot.setVelocity(shot.velocity().multiply(scale));
    HerbalismFidelity.cue(this, shot, SHOT_CUE, FxArgs.builder().integer("ticks", getConfig().shotTrailTicks).build(),
        FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> fallback.particle(FALLING_SPORE, 3, 0D, 0D, 0D, 0.15D, 0D));
  }

  /** A shot a slowed mob looses from inside the aura is slowed the tick after it leaves the bow. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef shot = e.projectile();
    EntityRef shooter = shot.shooter();
    Slowed slow = e.isCancelled() || shooter == null ? null : slowed.get(shooter.uuid());
    PlayerRef owner = slow == null ? null : AdaptApi.platform().host().player(slow.owner);
    if (slow == null || owner == null || slow.until < AdaptApi.clock().millis()) {
      return;
    }
    AdaptApi.scheduler().runEntity(shot, () -> {
      if (shot.isValid() && !shot.isDead()) {
        scale(owner, shot, slow.shotScale);
      }
    }, 1L);
  }

  /** A slowed mob lands only {@code 1 - attackSlow} of its melee swings: each swing adds that much credit. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof LivingRef mob)
        || mob instanceof PlayerRef) {
      return;
    }
    Slowed slow = slowed.get(mob.uuid());
    if (slow == null || slow.until < AdaptApi.clock().millis()) {
      return;
    }
    if (slow.credit < 1D) {
      slow.credit += 1D - slow.attackSlow;
      e.setCancelled(true);
      return;
    }
    slow.credit = slow.credit - 1D + (1D - slow.attackSlow);
  }

  /** The slow on {@code mob} now, or null; for tests and partner reads. */
  @Nullable Slowed slowed(UUID mob) {
    Slowed slow = slowed.get(mob);
    return slow == null || slow.until < AdaptApi.clock().millis() ? null : slow;
  }

  static final class Slowed {
    private final UUID owner;
    final double attackSlow;
    final double shotScale;
    private final long until;
    private double credit;

    private Slowed(UUID owner, double attackSlow, double shotScale, long until, double credit) {
      this.owner = owner;
      this.attackSlow = attackSlow;
      this.shotScale = shotScale;
      this.until = until;
      this.credit = credit;
    }
  }

  @ConfigDescription("Hostile mobs inside your Growth Aura or Wildgrowth move, swing and shoot slower.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Slowness strength on hostile mobs in the aura at levels 1, 2 and 3; 0 is Slowness I.", impact = "Higher values slow mobs in the aura harder.")
    int[] slowAmpByLevel = {0, 1, 1};
    @ConfigDoc(value = "Share of melee swings a slowed mob loses at levels 1, 2 and 3.", impact = "Higher values make mobs in the aura hit less often.")
    double[] attackSlowByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Speed a hostile mob's shot keeps inside the aura at levels 1, 2 and 3.", impact = "Lower values make shots crawl.")
    double[] projectileScaleByLevel = {0.6D, 0.5D, 0.4D};
    @ConfigDoc(value = "Attack speed players in the aura lose where PvP is allowed, at levels 1, 2 and 3.", impact = "Higher values slow enemy players' swings more.")
    double[] pvpAttackSlowByLevel = {0.1D, 0.15D, 0.2D};
    @ConfigDoc(value = "Share of the slow a boss takes.", impact = "Higher values slow bosses more.")
    double bossScale = 0.5D;
    @ConfigDoc(value = "Ticks each sweep's slow lasts; sweeps run each second, so it ends about a second after a mob leaves.", impact = "Higher values keep the slow on longer after leaving.")
    int effectTicks = 25;
    @ConfigDoc(value = "Ticks the spore trail follows a slowed shot.", impact = "Higher values draw a longer trail.")
    int shotTrailTicks = 12;
    @ConfigDoc(value = "How long a slowed shot is remembered so it is scaled only once, in milliseconds.", impact = "Lower values use less memory; too low could slow a shot twice.")
    long shotMemoryMillis = 30_000L;
  }
}
