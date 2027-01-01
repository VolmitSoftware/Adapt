package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Blocking, second ability: after a real melee hit, a raised shield keeps a shade of your swing striking
 * the nearest enemy in front of you once a second. The shade swings with your held weapon's attack damage and damage
 * enchantments, never with the last hit's number, and its strikes are ability damage that no on-hit effect reads.
 */
public final class StandingShade extends PairAbility<StandingShade.Config> {
  static final Id CUE = Id.adapt("chronos/standing_shade");
  private static final Id ATTACK_WEAK = Id.minecraft("entity.player.attack.weak");
  private static final double MILLIS_PER_TICK = 50D;

  private final Map<UUID, Watch> watches = new ConcurrentHashMap<>();

  public StandingShade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
  }

  /** One player's shade: when their last real melee hit landed and the task that swings it. */
  private static final class Watch {
    private volatile long lastHit;
    private volatile TaskHandle task;
  }

  /** The enemy one shade swing strikes. */
  private record Swing(LivingRef target) {
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(getConfig().intervalMillis, 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
  }

  /** A hit the player swung themselves opens or renews the six second window. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || AbilityDamage.dealing() || e.damage() <= 0D || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef) || e.entity().uuid().equals(player.uuid())
        || (e.cause() != DamageCause.ENTITY_ATTACK && e.cause() != DamageCause.ENTITY_SWEEP_ATTACK)
        || getActiveLevel(player) <= 0) {
      return;
    }
    long now = AdaptApi.clock().millis();
    Watch watch = watches.get(player.uuid());
    if (watch != null) {
      watch.lastHit = now;
      return;
    }
    Watch started = new Watch();
    started.lastHit = now;
    if (watches.putIfAbsent(player.uuid(), started) != null) {
      return;
    }
    long period = Math.max(1L, Math.round(getConfig().intervalMillis / MILLIS_PER_TICK));
    started.task = AdaptApi.scheduler().repeatEntity(player, () -> pulse(player, started), period, period,
        () -> watches.remove(player.uuid(), started));
  }

  private void pulse(PlayerRef player, Watch watch) {
    if (!player.isOnline() || player.isDead() || getActiveLevel(player) <= 0
        || AdaptApi.clock().millis() - watch.lastHit > getConfig().realHitWindowMillis) {
      stop(player, watch);
      return;
    }
    if (!player.isBlocking() || !BlockingShields.held(this, player)) {
      return;
    }
    LivingRef target = nearest(player);
    if (target != null) {
      fire(player, target, target.location(), false, new Swing(target));
    }
  }

  private void stop(PlayerRef player, Watch watch) {
    watches.remove(player.uuid(), watch);
    TaskHandle task = watch.task;
    if (task != null) {
      task.cancel();
    }
  }

  private LivingRef nearest(PlayerRef player) {
    Loc eye = player.location().add(0D, player.height() * 0.8D, 0D);
    Vec3 look = player.location().direction().normalize();
    double reach = getConfig().reach;
    double half = Math.cos(Math.toRadians(getConfig().coneDegrees / 2D));
    LivingRef best = null;
    double bestDistance = Double.MAX_VALUE;
    for (EntityRef entity : player.location().world().nearbyEntities(eye.position(), reach, reach, reach)) {
      if (!(entity instanceof LivingRef candidate) || candidate.uuid().equals(player.uuid()) || candidate.isDead()
          || !candidate.isValid() || Minions.isMinion(candidate)
          || !(candidate instanceof PlayerRef || candidate.has(EntityTrait.ENEMY))) {
        continue;
      }
      Vec3 to = candidate.location().add(0D, candidate.height() * 0.5D, 0D).position().subtract(eye.position());
      double distance = to.length();
      if (distance > reach || distance >= bestDistance || (distance > 1.0E-6D && to.normalize().dot(look) < half)
          || !TargetRules.harmable(this, player, candidate)) {
        continue;
      }
      best = candidate;
      bestDistance = distance;
    }
    return best;
  }

  @Override
  public Outcome run(BlockUse use) {
    Swing swing = context(Swing.class);
    PlayerRef player = use.player();
    if (swing == null || !swing.target().isValid() || swing.target().isDead()) {
      return Outcome.MISSED;
    }
    LivingRef target = swing.target();
    ItemRef weapon = player.inventory().mainHand();
    double share = byLevel(getConfig().shareByLevel, use.level()) * (target instanceof PlayerRef ? getConfig().playerShare : 1D);
    double amount = (player.attributeValue(Attributes.ATTACK_DAMAGE) + EnchantBoost.damageBonus(weapon, target)) * share;
    if (!(amount > 0D)) {
      return Outcome.MISSED;
    }
    AbilityDamage.deal(target, amount, player);
    Vec3 toward = target.location().add(0D, target.height() * 0.5D, 0D).position()
        .subtract(player.location().add(0D, player.height() * 0.8D, 0D).position());
    cue(player, new FxCue(CUE, FxArgs.builder().vector("dir", toward.normalize()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.dust(SkillMaterial.CHRONOS_AMETHYST, 0.8F), 5, toward.x() * 0.4D, 1D + toward.y() * 0.4D,
            toward.z() * 0.4D, 0.15D, 0D)
        .sound(ATTACK_WEAK, 0.5F, 0.8F)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_HIT, 0.25F, 1.2F));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Watch watch = watches.remove(e.player().uuid());
    if (watch != null && watch.task != null) {
      watch.task.cancel();
    }
  }

  @Override
  public void unregister() {
    for (Watch watch : watches.values()) {
      TaskHandle task = watch.task;
      if (task != null) {
        task.cancel();
      }
    }
    watches.clear();
    super.unregister();
  }

  @ConfigDescription("While your shield is raised after a real melee hit, a shade of your swing strikes the nearest enemy in front of you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds between shade swings.", impact = "Lower values swing more often.")
    long intervalMillis = 1000L;
    @ConfigDoc(value = "Share of your weapon's attack damage and damage enchantments one swing deals at levels 1, 2 and 3.", impact = "Higher values make the shade hit harder.")
    double[] shareByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "Further multiplier on a swing that hits a player.", impact = "Lower values spare players more.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "How far in front the shade reaches, in blocks.", impact = "Higher values strike enemies farther away.")
    double reach = 3.5D;
    @ConfigDoc(value = "Full angle of the cone in front of you the shade strikes into, in degrees.", impact = "Higher values cover more of the front.")
    double coneDegrees = 60D;
    @ConfigDoc(value = "Milliseconds after your last real melee hit that the shade keeps swinging.", impact = "Higher values let a turtle keep the shade longer.")
    long realHitWindowMillis = 6000L;
  }
}
