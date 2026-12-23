package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosRoot;
import art.arcane.adapt.content.adaptation.chronos.ChronosTime;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Golemancy, second ability: every melee hit by a golem you own stops the mob in time for a moment and
 * marks it, so you and your golems hit it harder until the mark runs out. Each mob can be stopped once per gate.
 */
public final class ClockworkGuard extends PairAbility<ClockworkGuard.Config> {
  static final Id CUE = Id.adapt("chronos/clockwork_guard");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int PRUNE_AT = 256;

  private final Map<UUID, Mark> marks = new ConcurrentHashMap<>();
  private final Map<UUID, Long> gates = new ConcurrentHashMap<>();

  public ClockworkGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_chestplate"));
  }

  /** A stopped mob: whose crew hits it harder, by how much, and until when. */
  private record Mark(UUID owner, double bonus, long until) {
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().freezeTicksByLevel, level) * 50L, 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 2);
  }

  @Override
  public void unregister() {
    marks.clear();
    gates.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID owner = e.player().uuid();
    marks.values().removeIf((Mark mark) -> mark.owner().equals(owner));
  }

  /** A golem's melee hit: stops and marks the mob it landed on. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef victim) || victim instanceof PlayerRef) {
      return;
    }
    UUID ownerId = GolemancyRuntime.owner(e.damager());
    PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    if (owner == null || getActiveLevel(owner) <= 0 || gated(victim.uuid()) || !stoppable(owner, victim)) {
      return;
    }
    fire(owner, victim, victim.location(), false, e);
  }

  /** The owner, a projectile of the owner and the owner's golems hit a marked mob harder. */
  @Handle(priority = EventPriority.HIGH)
  public void bonus(EntityDamageByEntityEvent e) {
    if (marks.isEmpty() || e.isCancelled() || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    Mark mark = marks.get(victim.uuid());
    if (mark == null) {
      return;
    }
    if (mark.until() <= AdaptApi.clock().millis() || victim.isDead()) {
      marks.remove(victim.uuid(), mark);
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(mark.owner());
    if (owner == null || getActiveLevel(owner) <= 0 || !crew(mark.owner(), e.damager())) {
      return;
    }
    e.setDamage(e.damage() * (1D + mark.bonus()));
  }

  private static boolean crew(UUID owner, EntityRef damager) {
    if (damager instanceof ProjectileRef shot && shot.shooter() != null) {
      return owner.equals(shot.shooter().uuid());
    }
    return owner.equals(damager.uuid()) || owner.equals(GolemancyRuntime.owner(damager));
  }

  private boolean gated(UUID mob) {
    Long until = gates.get(mob);
    return until != null && until > AdaptApi.clock().millis();
  }

  /** A hostile mob the crew may harm: never a player, pet, villager, golem or anything claimed or protected. */
  private boolean stoppable(PlayerRef owner, LivingRef mob) {
    return mob.has(EntityTrait.ENEMY) && !mob.isDead() && !TargetRules.claimed(mob) && TargetRules.harmable(this, owner, mob);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(use.target() instanceof LivingRef victim) || gated(victim.uuid())) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    int level = use.level();
    boolean boss = TargetRules.isBoss(victim);
    int ticks = byLevel(getConfig().freezeTicksByLevel, level);
    long now = AdaptApi.clock().millis();
    prune(now);
    gates.put(victim.uuid(), now + getConfig().gateMillis);
    double bonus = byLevel(getConfig().bonusByLevel, level) * (boss ? getConfig().bossShare : 1D);
    marks.put(victim.uuid(), new Mark(owner.uuid(), bonus, now + getConfig().markMillis));
    if (boss) {
      if (!ChronosTime.slow(victim, ticks, getConfig().bossSlowAmplifier)) {
        victim.addEffect(EffectInstance.of(SLOWNESS, ticks, getConfig().bossSlowAmplifier));
      }
    } else {
      ChronosRoot.freeze(victim, ticks, getConfig().freezeAmplifier);
    }
    stopFx(victim, owner, ticks);
    return Outcome.QUIET;
  }

  /** The stop on the mob: a brass clock face over its head for as long as it is held, a very quiet anvil strike. */
  private void stopFx(LivingRef victim, PlayerRef owner, int ticks) {
    double height = victim.height();
    double width = victim.width();
    cue(victim, new FxCue(CUE, FxArgs.builder().integer("ticks", ticks).number("height", height).number("width", width).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter cueFx) -> cueFx
        .particle(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.8F), 4, 0D, height + 0.3D, 0D, 0.25D, 0D)
        .sound(Sounds.BLOCK_ANVIL_LAND, getConfig().soundVolume, 1.8F));
    Loc face = victim.location().add(0D, height + 0.35D, 0D);
    ChronosCues.packCard(this, face, owner, PackLook.TIME_DIAL, SkillMaterial.CHRONOS_BRASS,
        Math.max(0.6D, 0.9D * width), Quat.IDENTITY, ticks);
  }

  private void prune(long now) {
    if (gates.size() > PRUNE_AT) {
      gates.values().removeIf((Long until) -> until <= now);
    }
    if (marks.size() > PRUNE_AT) {
      marks.values().removeIf((Mark mark) -> mark.until() <= now);
    }
  }

  @ConfigDescription("Mobs your golems hit are stopped in time for a moment and take more damage from you and your golems.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a mob is stopped at levels 1, 2 and 3.", impact = "Higher values hold mobs still longer.")
    int[] freezeTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "How long a stopped mob stays marked, in milliseconds.", impact = "Higher values give the crew longer to use the mark.")
    long markMillis = 4000L;
    @ConfigDoc(value = "Extra damage a marked mob takes from you and your golems at levels 1, 2 and 3, as a share.", impact = "Higher values make marked mobs die faster.")
    double[] bonusByLevel = {0.25D, 0.35D, 0.5D};
    @ConfigDoc(value = "Share of the bonus a boss takes; bosses are slowed, not stopped.", impact = "Higher values make bosses take more of the bonus.")
    double bossShare = 0.5D;
    @ConfigDoc(value = "Time before the same mob can be stopped again, in milliseconds.", impact = "Higher values stop the same mob less often.")
    long gateMillis = 4000L;
    @ConfigDoc(value = "Slowness amplifier of the stop where entity ticks cannot be stopped.", impact = "Higher values hold the mob more still.")
    int freezeAmplifier = 6;
    @ConfigDoc(value = "Slowness amplifier a boss gets instead of being stopped; 3 is Slowness IV.", impact = "Higher values slow bosses more.")
    int bossSlowAmplifier = 3;
    @ConfigDoc(value = "Volume of the anvil strike that marks a stop.", impact = "Higher values make the strike louder.")
    float soundVolume = 0.12F;
  }
}
