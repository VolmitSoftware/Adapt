package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeCleave;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Axes, third ability: a fully charged pickaxe hit cleaves the hostiles beside the target in an arc
 * and shreds every creature it touches, and each natural block you mine with hostiles close in front sweeps the same
 * arc, so you keep mining while they take hits. At level 3 the third charged hit on one target breaks its guard.
 */
public final class HaftedPick extends PairAbility<HaftedPick.Config> {
  /** Vanilla scales a melee hit by 0.2 plus 0.8 times the charge squared. */
  private static final double WEAK_SHARE = 0.2D;
  private final AxeCleaveArc arc = new AxeCleaveArc(this, () -> false);
  /** Player, then the charge read before vanilla reset it for the swing. */
  private final Map<UUID, Swing> swings = new ConcurrentHashMap<>();
  private final Map<UUID, Chain> chains = new ConcurrentHashMap<>();
  private final Map<UUID, Long> sweeps = new ConcurrentHashMap<>();

  public HaftedPick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_pickaxe"));
    requires(AxeCleave.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().arcByLevel, level), 0) + "°", 1);
    statLore(v, Format.pc(byLevel(getConfig().sweepShareByLevel, level), 0), 2);
  }

  /** What the mining sweep starts from: the nearest hostile in front. */
  private record Sweep(LivingRef primary) {
  }

  /** One swing's charge, read before vanilla reset it. */
  private record Swing(UUID target, long tick, float strength) {
  }

  /** Charged hits on one target in a row. */
  private record Chain(UUID target, int hits, long firstAt) {
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PrePlayerAttackEntityEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !e.willAttack() || !(e.attacked() instanceof LivingRef target) || getActiveLevel(player) <= 0) {
      return;
    }
    swings.put(player.uuid(), new Swing(target.uuid(), AdaptApi.clock().tick(), player.attackStrength()));
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.dealing() || e.damage() <= 0D
        || !ItemKinds.isPickaxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || arc.isCleaving(target.uuid(), AdaptApi.clock().millis())
        || strength(player, target, e.damage()) < getConfig().minCharge) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (e.protectionProbe() || level <= 0 || !PickaxeSignals.ownNaturalBreak(e)) {
      return;
    }
    long now = AdaptApi.clock().millis();
    Long last = sweeps.get(player.uuid());
    if (last != null && now - last < byLevel(getConfig().sweepGapMillisByLevel, level)) {
      return;
    }
    LivingRef primary = nearestInFront(player);
    if (primary != null) {
      fire(player, primary, primary.location(), false, new Sweep(primary));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    chains.remove(e.player().uuid());
    sweeps.remove(e.player().uuid());
    swings.remove(e.player().uuid());
  }

  /**
   * The charge read before the swing when the server posted that event for this target this tick or the last, else read
   * back from the damage against the player's attack damage.
   */
  private float strength(PlayerRef player, LivingRef target, double damage) {
    Swing swing = swings.remove(player.uuid());
    if (swing != null && swing.target().equals(target.uuid()) && AdaptApi.clock().tick() - swing.tick() <= 1L) {
      return swing.strength();
    }
    double full = player.attributeValue(Attributes.ATTACK_DAMAGE);
    if (Double.isNaN(full) || full <= 0D || damage >= full) {
      return 1F;
    }
    return (float) Math.sqrt(Math.max(0D, (damage / full - WEAK_SHARE) / (1D - WEAK_SHARE)));
  }

  /** The nearest hostile mob within reach in the player's front cone, or null. */
  private LivingRef nearestInFront(PlayerRef player) {
    Config config = getConfig();
    Vec3 look = player.eyeLocation().direction().normalize();
    Vec3 eye = player.eyeLocation().position();
    double minDot = Math.cos(Math.toRadians(config.frontHalfArcDegrees));
    LivingRef nearest = null;
    double best = Double.MAX_VALUE;
    for (LivingRef target : AxesKit.around(player, player.location(), config.miningReach)) {
      Vec3 to = target.location().add(0D, target.height() * 0.5D, 0D).position().subtract(eye);
      double distance = to.length();
      if (target instanceof PlayerRef || !AdaptationDamageTargets.allows(target, true) || distance < 1.0E-4D
          || to.multiply(1D / distance).dot(look) < minDot || distance >= best || !canDamageTarget(player, target)) {
        continue;
      }
      best = distance;
      nearest = target;
    }
    return nearest;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    Sweep sweep = context(Sweep.class);
    if (hit != null && hit.entity() instanceof LivingRef primary) {
      return charged(player, primary, hit.damage(), use.level());
    }
    return sweep == null ? Outcome.MISSED : mining(player, sweep.primary(), use.level());
  }

  private Outcome charged(PlayerRef player, LivingRef primary, double damage, int level) {
    Config config = getConfig();
    long now = AdaptApi.clock().millis();
    List<LivingRef> targets = arc.targets(player, primary, config.radius, byLevel(config.arcByLevel, level) / 2D,
        config.maxTargets, config.cleavePlayers, config.ignorePassive);
    double share = damage * byLevel(config.shareByLevel, level);
    PickaxeAxesKit.shred(player, primary, 1);
    for (LivingRef target : targets) {
      arc.strike(target, player, share, now, (LivingRef struck) -> PickaxeAxesKit.shred(player, struck, 1));
    }
    boolean heavy = level >= config.heavyLevel && chain(player, primary, now);
    if (heavy) {
      SkillAxes axes = AdaptApi.content().skill(SkillAxes.ID).filter(SkillAxes.class::isInstance)
          .map(SkillAxes.class::cast).orElse(null);
      if (axes != null) {
        axes.landHeavyBlow(player, primary);
      }
    }
    sweepCue(player, level, targets.size() + 1, heavy);
    return Outcome.QUIET;
  }

  private Outcome mining(PlayerRef player, LivingRef primary, int level) {
    Config config = getConfig();
    long now = AdaptApi.clock().millis();
    double damage = player.attributeValue(Attributes.ATTACK_DAMAGE) * byLevel(config.sweepShareByLevel, level);
    List<LivingRef> targets = new ArrayList<>();
    targets.add(primary);
    targets.addAll(arc.targets(player, primary, config.miningReach, byLevel(config.arcByLevel, level) / 2D,
        config.maxTargets, false, true));
    for (LivingRef target : targets) {
      arc.strike(target, player, damage, now, (LivingRef struck) -> PickaxeAxesKit.shred(player, struck, 1));
    }
    sweeps.put(player.uuid(), now);
    sweepCue(player, level, targets.size(), false);
    return Outcome.QUIET;
  }

  /** Counts the charged hit on {@code target}; true on the hit that completes a run of {@code heavyHits}. */
  private boolean chain(PlayerRef player, LivingRef target, long now) {
    Config config = getConfig();
    Chain chain = chains.get(player.uuid());
    boolean continues = chain != null && chain.target().equals(target.uuid())
        && now - chain.firstAt() <= config.heavyWindowMillis;
    int hits = continues ? chain.hits() + 1 : 1;
    if (hits >= config.heavyHits) {
      chains.remove(player.uuid());
      return true;
    }
    chains.put(player.uuid(), new Chain(target.uuid(), hits, continues ? chain.firstAt() : now));
    return false;
  }

  private void sweepCue(PlayerRef player, int level, int hits, boolean heavy) {
    Config config = getConfig();
    Vec3 look = player.location().direction();
    cue(player.location().add(0, config.cueHeight, 0), new FxCue(PickaxesDeclarations.CUE_HAFTED_CLEAVE,
            FxArgs.builder().vector("direction", look).number("span", byLevel(config.arcByLevel, level))
                .integer("hits", hits).flag("heavy", heavy).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          fallback.particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0D, 0D)
              .sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.5F, 1.3F);
          if (heavy) {
            fallback.sound(Sounds.ITEM_SHIELD_BREAK, 0.5F, 1.2F);
          }
        });
  }

  @ConfigDescription("A full pickaxe swing cleaves the hostiles beside the target and shreds them, and each block you mine sweeps the hostiles in front of you; the third hit on one target breaks its guard.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Full width of the cleave arc in degrees at levels 1, 2 and 3.", impact = "Higher values reach hostiles farther to the side.")
    double[] arcByLevel = {90D, 120D, 150D};
    @ConfigDoc(value = "Share of a charged hit the other hostiles in the arc take, at levels 1, 2 and 3.", impact = "Higher values clear crowds faster.")
    double[] shareByLevel = {0.5D, 0.7D, 0.9D};
    @ConfigDoc(value = "Share of the pickaxe's attack damage each mining sweep deals, at levels 1, 2 and 3.", impact = "Higher values make mining a fight.")
    double[] sweepShareByLevel = {0.4D, 0.55D, 0.7D};
    @ConfigDoc(value = "Milliseconds between mining sweeps, at levels 1, 2 and 3.", impact = "Lower values sweep on more of the blocks you break.")
    long[] sweepGapMillisByLevel = {500L, 400L, 300L};
    @ConfigDoc(value = "Attack charge, 0 to 1, a hit needs to cleave.", impact = "Higher values demand a fuller swing.")
    double minCharge = 0.9D;
    @ConfigDoc(value = "Blocks around the target the charged cleave reaches.", impact = "Higher values reach farther.")
    double radius = 3D;
    @ConfigDoc(value = "Blocks in front of you a hostile must be within for the mining sweep to start.", impact = "Higher values sweep from farther away.")
    double miningReach = 3D;
    @ConfigDoc(value = "Half the width in degrees of the cone in front of you that starts a mining sweep.", impact = "Higher values sweep for hostiles more to the side.")
    double frontHalfArcDegrees = 60D;
    @ConfigDoc(value = "Most other creatures one cleave or sweep strikes.", impact = "Higher values reach more of a crowd.")
    int maxTargets = 6;
    @ConfigDoc(value = "Whether a charged hit also cleaves other players where PvP is allowed.", impact = "Off keeps players out of the arc.")
    boolean cleavePlayers = true;
    @ConfigDoc(value = "Whether the arc skips passive and neutral mobs.", impact = "On keeps livestock and neutral mobs out of the arc.")
    boolean ignorePassive = false;
    @ConfigDoc(value = "Level from which the third hit on one target breaks its guard.", impact = "Lower values give the guard break sooner.")
    int heavyLevel = 3;
    @ConfigDoc(value = "Charged hits on one target in a row that land the guard break.", impact = "Higher values need a longer run.")
    int heavyHits = 3;
    @ConfigDoc(value = "Milliseconds, from the first hit, a run of charged hits has to complete.", impact = "Higher values forgive slower fights.")
    long heavyWindowMillis = 4_000L;
    @ConfigDoc(value = "Blocks above your feet the sweep is drawn at.", impact = "Higher values draw the arc higher.")
    double cueHeight = 0.9D;
  }
}
