package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kinetics leading Golemancy, second ability: a landed smash or a running spear hit makes each of your golems call.
 * Hostile mobs near a calling golem turn on it instead of you, and the golem takes less damage while the call holds.
 */
public final class BulwarkCall extends PairAbility<BulwarkCall.Config> {
  static final Id CUE = Id.adapt("kinetics/bulwark_call");
  private final Map<UUID, KineticsKit.Run> runs = playerState();
  private final Map<UUID, Taunt> taunts = new ConcurrentHashMap<>();
  private final Map<UUID, Long> ready = new ConcurrentHashMap<>();

  public BulwarkCall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().tauntRadiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().tauntTicksByLevel, level) * 50L, 0), 2);
    statLore(v, Format.pc(byLevel(getConfig().reductionByLevel, level), 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    taunts.clear();
    ready.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0) {
      fire(p, e.target(), p.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      KineticsKit.track(runs, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    runs.remove(e.player().uuid());
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat != null && getActiveLevel(combat.attacker()) > 0
        && KineticsKit.speed(runs, combat.attacker()) >= getConfig().spearSpeed) {
      fire(combat.attacker(), combat.target(), combat.target().location(), false);
    }
  }

  /** A calling golem takes its share off every hit while the call holds. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    Taunt taunt = taunts.get(e.entity().uuid());
    if (taunt == null) {
      return;
    }
    if (taunt.until() < AdaptApi.clock().tick()) {
      taunts.remove(e.entity().uuid(), taunt);
      return;
    }
    e.setDamage(e.damage() * (1D - taunt.reduction()));
  }

  /** A hostile mob near a calling golem that picks its owner as a target takes the nearest calling golem instead. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    LivingRef target = e.target();
    if (taunts.isEmpty() || !(target instanceof PlayerRef) || !(e.entity() instanceof LivingRef mob) || !hostile(mob)) {
      return;
    }
    long now = AdaptApi.clock().tick();
    Taunt best = null;
    double bestDistance = Double.MAX_VALUE;
    for (Taunt taunt : taunts.values()) {
      if (taunt.until() < now) {
        taunts.remove(taunt.golem().uuid(), taunt);
        continue;
      }
      Loc at = taunt.golem().location();
      double distance = mob.location().sameWorld(at) ? mob.location().distanceSquared(at) : Double.MAX_VALUE;
      if (taunt.owner().equals(target.uuid()) && taunt.golem().isValid() && !taunt.golem().isDead()
          && distance <= taunt.radius() * taunt.radius() && distance < bestDistance) {
        best = taunt;
        bestDistance = distance;
      }
    }
    if (best != null) {
      e.setTarget(best.golem());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Config c = getConfig();
    long now = AdaptApi.clock().tick();
    ready.values().removeIf((Long until) -> until < now);
    double radius = byLevel(c.tauntRadiusByLevel, use.level());
    long until = now + byLevel(c.tauntTicksByLevel, use.level());
    double reduction = byLevel(c.reductionByLevel, use.level());
    int called = 0;
    for (MobRef golem : LanceRally.golems(p, c.callRange, KineticsKit.MAX_CREATURES)) {
      if (ready.containsKey(golem.uuid())) {
        continue;
      }
      ready.put(golem.uuid(), now + c.perGolemCooldownMillis / 50L);
      taunts.put(golem.uuid(), new Taunt(golem, p.uuid(), until, radius, reduction));
      pull(p, golem, radius);
      call(p, golem, radius, called == 0);
      called++;
    }
    if (called == 0) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(p, this, c.perGolemCooldownMillis);
    return Outcome.QUIET;
  }

  /** Turns the hostile mobs around a calling golem that were after the owner, or after nothing, onto the golem. */
  private void pull(PlayerRef p, MobRef golem, double radius) {
    for (LivingRef foe : KineticsKit.foes(this, p, golem.location(), radius, KineticsKit.MAX_CREATURES)) {
      if (!hostile(foe) || !(foe instanceof MobRef mob)) {
        continue;
      }
      LivingRef current = mob.target();
      if (current == null || current.uuid().equals(p.uuid())) {
        mob.setTarget(golem);
      }
    }
  }

  private void call(PlayerRef p, MobRef golem, double radius, boolean lead) {
    AccentPort.current().play(golem, AccentPort.Accent.ARMS_RAISED);
    cue(golem, new FxCue(CUE, KineticsKit.args(this).number("radius", radius)
            .integer("lead", lead ? 1 : 0).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
          fx.burst(Particles.CRIT, 10, 0.6D);
          if (lead) {
            fx.sound(Id.minecraft("entity.iron_golem.repair"), 0.9F, 0.7F);
          }
        });
  }

  private static boolean hostile(LivingRef mob) {
    return !(mob instanceof PlayerRef) && mob.has(EntityTrait.MONSTER) && !TargetRules.isBoss(mob)
        && !TargetRules.claimed(mob);
  }

  private record Taunt(MobRef golem, UUID owner, long until, double radius, double reduction) {
  }

  @ConfigDescription("A landed mace smash or a running spear hit makes your golems call: hostile mobs near them turn on the golems instead of you, and the golems take less damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far from you a golem still hears the call, in blocks.", impact = "Higher values call golems from farther away.")
    double callRange = 16D;
    @ConfigDoc(value = "Radius around each golem in which hostile mobs turn on it at levels 1, 2 and 3, in blocks.", impact = "Higher values pull in mobs from farther away.")
    double[] tauntRadiusByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "How long the call holds at levels 1, 2 and 3, in ticks.", impact = "Higher values keep mobs on the golems longer.")
    long[] tauntTicksByLevel = {80L, 120L, 160L};
    @ConfigDoc(value = "Share of damage a calling golem does not take at levels 1, 2 and 3.", impact = "Higher values make calling golems tougher.")
    double[] reductionByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Time before the same golem can call again, in milliseconds.", impact = "Higher values slow the rhythm of calls.")
    long perGolemCooldownMillis = 10_000L;
    @ConfigDoc(value = "Least run speed of a spear hit that calls, in blocks per tick.", impact = "Higher values need a faster run.")
    double spearSpeed = 0.12D;
  }
}
