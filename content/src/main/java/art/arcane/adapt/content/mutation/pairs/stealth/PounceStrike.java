package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.StealthExecution;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Stealth leading Agility, third ability: a hit within a moment of a Skyrunner air dash or wall release, or the landing
 * of a Gargoyle dive, on a creature that could not see you when the approach began, is a Death Mark execution up to a
 * raised health cap. It fires while Death Mark cools down and leaves that cooldown alone.
 */
public final class PounceStrike extends PairAbility<PounceStrike.Config> {
  private static final Id PHANTOM = Id.minecraft("phantom_membrane");
  private final Map<UUID, Approach> approaches = playerState();
  private Subscription dashHook = Subscription.NONE;
  private Subscription releaseHook = Subscription.NONE;

  public PounceStrike(MutationSlot slot) {
    super(slot, Config.class, PHANTOM);
    requires(DeathMark.ID, Skyrunner.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().capMultByLevel, level), 2) + "x", 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    dashHook = Skyrunner.onDash(this::approach);
    releaseHook = Skyrunner.onLatchRelease(this::approach);
  }

  @Override
  public void unregister() {
    dashHook.cancel();
    releaseHook.cancel();
    approaches.clear();
    super.unregister();
  }

  /** A dash began or a wall was let go: records which creatures nearby could not see the player at this moment. */
  void approach(PlayerRef player) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    Set<UUID> eligible = new HashSet<>();
    int checked = 0;
    for (EntityRef entity : StealthCore.nearbyEntities(player.location(), getConfig().snapshotRadius,
        (EntityRef candidate) -> candidate instanceof MobRef)) {
      if (++checked > getConfig().snapshotLimit) {
        break;
      }
      if (entity instanceof MobRef mob && eligible(player, mob)) {
        eligible.add(mob.uuid());
      }
    }
    approaches.put(player.uuid(), new Approach(AdaptApi.clock().millis() + getConfig().windowMillis, eligible,
        player.location().position()));
  }

  /**
   * A Gargoyle dive was launched at {@code target}: its eligibility is read now, and the landing hit counts for
   * {@code millis} whatever the dash window.
   */
  public void dive(PlayerRef player, LivingRef target, long millis) {
    Set<UUID> eligible = getActiveLevel(player) > 0 && eligible(player, target) ? Set.of(target.uuid()) : Set.of();
    approaches.put(player.uuid(), new Approach(AdaptApi.clock().millis() + millis, eligible, player.location().position()));
  }

  /** The landing of a Gargoyle dive: the strike on {@code target}; false when it is not a pounce. */
  public boolean strike(PlayerRef player, LivingRef target) {
    Approach approach = approaches.get(player.uuid());
    if (approach == null || !approach.covers(target)) {
      return false;
    }
    return fire(player, target, target.location(), false);
  }

  /** Whether a pounce on {@code mob} would kill it now: eligible, within the raised cap and ready. */
  public boolean wouldKill(PlayerRef player, LivingRef mob) {
    int level = getActiveLevel(player);
    if (level <= 0 || !eligible(player, mob) || !readyToFire(player)) {
      return false;
    }
    return StealthExecution.maxHealth(mob) <= raisedCap(player, mob, level);
  }

  /** The creature was not targeting the player and could not see them, and may be executed at all. */
  private static boolean eligible(PlayerRef player, LivingRef target) {
    if (TargetRules.claimed(target) || !StealthExecution.isExecutable(player, target)) {
      return false;
    }
    if (target instanceof MobRef mob) {
      LivingRef hunted = mob.target();
      if (hunted != null && hunted.uuid().equals(player.uuid())) {
        return false;
      }
    }
    return StealthKit.unseenBy(player, target);
  }

  private double raisedCap(PlayerRef player, LivingRef target, int level) {
    return StealthExecution.cap(player, target) * byLevel(getConfig().capMultByLevel, level);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null) {
      return;
    }
    PlayerRef player = combat.attacker();
    Approach approach = approaches.get(player.uuid());
    if (approach == null || !approach.covers(combat.target())) {
      return;
    }
    fire(player, combat.target(), combat.target().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PlayerRef player = use.player();
    Approach approach = approaches.get(player.uuid());
    if (target == null || approach == null || !approach.covers(target) || !TargetRules.harmable(this, player, target)) {
      return Outcome.MISSED;
    }
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    if (!StealthExecution.execute(player, target, raisedCap(player, target, use.level()), true, false, hit)) {
      return Outcome.MISSED;
    }
    StealthExecution.exclude(target, player.uuid(), AdaptApi.clock().millis() + getConfig().excludeMillis);
    approaches.remove(player.uuid());
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    cue(target.location(), new FxCue(StealthDeclarations.cue("pounce"), FxArgs.builder()
            .vector("from", approach.from()).number("height", target.height()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .burst(Particles.CRIT, 3, 0.14D).sound(Sounds.ENTITY_PHANTOM_FLAP, 0.6F, 0.7F));
    addStat(player, "stealth.pounce-strike.pounces", 1);
    return Outcome.QUIET;
  }

  private record Approach(long until, Set<UUID> eligible, Vec3 from) {
    boolean covers(LivingRef target) {
      return AdaptApi.clock().millis() <= until && eligible.contains(target.uuid());
    }
  }

  @ConfigDescription("A hit just after a Skyrunner dash, wall release or Gargoyle dive, on a creature that could not see you, executes it like Death Mark up to a raised health cap.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far past Death Mark's health cap a pounce kills, at levels 1, 2 and 3, as a multiple of the cap.", impact = "Higher values let pounces kill tougher creatures.")
    double[] capMultByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "How long after a dash or wall release the hit must land, in milliseconds.", impact = "Higher values give more time to strike.")
    long windowMillis = 1_500L;
    @ConfigDoc(value = "How far around you creatures are checked for having seen you when a dash or release begins, in blocks.", impact = "Higher values consider creatures farther away.")
    double snapshotRadius = 24D;
    @ConfigDoc(value = "Most creatures checked when a dash or release begins.", impact = "Higher values cost more in crowded places.")
    int snapshotLimit = 32;
    @ConfigDoc(value = "How long Death Mark ignores a creature this ability executed, in milliseconds.", impact = "Keeps Death Mark from striking the same hit twice.")
    long excludeMillis = 1_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
