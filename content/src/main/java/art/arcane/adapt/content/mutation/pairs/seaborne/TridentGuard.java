package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardRaise;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Seaborne leading Blocking, first ability: with a shield in the off hand a drawn trident blocks like a raised shield,
 * running Blocking's guard chain timed from the draw, and each hit it stops loads the throw with more damage and a
 * Storm Strike bolt on what it hits. On a mutated Blocking line the timed parry is Mirror Guard's: the draw is
 * reported as its raise, a hit inside its window is left to its timed negate, and one it refuses is blocked here at
 * MONITOR so the guard never lets a frontal hit through.
 */
public final class TridentGuard extends PairAbility<TridentGuard.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Set<DamageCause> BLOCKABLE = EnumSet.of(DamageCause.ENTITY_ATTACK, DamageCause.ENTITY_SWEEP_ATTACK,
      DamageCause.PROJECTILE);

  private final Map<UUID, Draw> draws = playerState();
  /** Loaded throws in flight, by trident. */
  private final Map<UUID, Loaded> loaded = new ConcurrentHashMap<>();
  /** Owner, then struck player, then when the last knockdown slowed them. */
  private final Map<UUID, Map<UUID, Long>> slowedAt = playerState();
  /** The hit each player's guard left to Mirror Guard's timed raise, by dispatch. */
  private final Map<UUID, Long> deferred = playerState();
  private final Subscription timedNegates;

  public TridentGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
    timedNegates = MirrorGuard.onCancel(this::timedNegate);
  }

  @Override
  public void unregister() {
    timedNegates.cancel();
    loaded.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().chargesByLevel, level), 1);
    statLore(v, "+" + Format.pc(byLevel(getConfig().damagePerChargeByLevel, level), 0), 2);
    statLore(v, Format.duration(getConfig().chargeExpireMillis, 0), 3);
  }

  /** The draw starts: Perfect Guard is timed from here. */
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if ((e.action() != InteractAction.RIGHT_CLICK_AIR && e.action() != InteractAction.RIGHT_CLICK_BLOCK)
        || !e.hasItem() || !SeaborneKit.TRIDENT.equals(e.item().type()) || getActiveLevel(e.player()) <= 0) {
      return;
    }
    Draw draw = draws.computeIfAbsent(e.player().uuid(), (UUID ignored) -> new Draw());
    long now = System.currentTimeMillis();
    if (!draw.holds(now, getConfig().chargeExpireMillis)) {
      draw.charges = 0;
    }
    draw.drawnAt = now;
    draw.endedAt = 0L;
    MirrorGuard.raisedAt(e.player(), now);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerStopUsingItemEvent e) {
    Draw draw = draws.get(e.player().uuid());
    if (draw != null && SeaborneKit.TRIDENT.equals(e.item().type())) {
      draw.endedAt = System.currentTimeMillis();
    }
  }

  /** A frontal hit on a drawn trident with an off-hand shield is blocked as a raised shield would block it. */
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void guard(EntityDamageByEntityEvent e) {
    PlayerRef player = guarding(e);
    if (player == null) {
      return;
    }
    Draw draw = draws.computeIfAbsent(player.uuid(), (UUID ignored) -> new Draw());
    MirrorGuard mirror = PairAbility.owned(MirrorGuard.ID, MirrorGuard.class);
    long window = mirror == null ? 0L : mirror.windowMillis(player);
    if (window > 0L && System.currentTimeMillis() - draw.drawnAt <= window + GuardRaise.slack()) {
      deferred.put(player.uuid(), e.dispatchId());
      return;
    }
    block(player, draw, e);
  }

  /** A hit left to Mirror Guard's timed raise that it refused, as while it cools down, is still blocked. */
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void refused(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Long dispatch = deferred.remove(player.uuid());
    if (dispatch != null && dispatch == e.dispatchId() && guarding(e) != null) {
      block(player, draws.computeIfAbsent(player.uuid(), (UUID ignored) -> new Draw()), e);
    }
  }

  /** Mirror Guard's timed raise negated a hit on the drawn trident: it loads a charge like any other block. */
  private void timedNegate(PlayerRef player, EntityDamageByEntityEvent hit) {
    Draw draw = draws.get(player.uuid());
    LivingRef attacker = BlockingParry.attacker(hit.damager());
    if (draw == null || !drawn(player) || getActiveLevel(player) <= 0) {
      return;
    }
    if (hit.damager() instanceof LivingRef striker && ItemKinds.isAxe(striker.equipment(EquipmentSlot.MAIN_HAND))) {
      disable(player, draw);
    }
    if (natural(player, attacker)) {
      fire(player, attacker, player.location(), false, new Load(draw));
    }
  }

  /** An axe on the guard puts the shield on cooldown and ends the draw, as it would a raised shield. */
  private void disable(PlayerRef player, Draw draw) {
    player.setCooldown(BlockingShields.SHIELD, getConfig().axeDisableTicks);
    player.stopUsingItem();
    draw.endedAt = System.currentTimeMillis();
  }

  /** The player when {@code e} is a frontal hit their drawn trident and unbroken off-hand shield can guard, else null. */
  private @Nullable PlayerRef guarding(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !BLOCKABLE.contains(e.cause()) || e.damage() <= 0D
        || AbilityDamage.dealing() || !drawn(player) || getActiveLevel(player) <= 0 || !readyToFire(player)) {
      return null;
    }
    ItemRef shield = player.inventory().offHand();
    if (!BlockingShields.isShield(shield) || player.hasCooldown(BlockingShields.SHIELD) || player.hasCooldown(shield.type())
        || !shield.isUnbreakable() && shield.maxDamage() - shield.damage() <= 1 || !BlockingShields.inFront(player, e.damager())) {
      return null;
    }
    return player;
  }

  private void block(PlayerRef player, Draw draw, EntityDamageByEntityEvent e) {
    ItemRef shield = player.inventory().offHand();
    LivingRef attacker = BlockingParry.attacker(e.damager());
    boolean axe = e.damager() instanceof LivingRef striker && ItemKinds.isAxe(striker.equipment(EquipmentSlot.MAIN_HAND));
    if (!BlockingShields.blockAs(this, player, e, shield, draw.drawnAt)) {
      return;
    }
    if (axe) {
      disable(player, draw);
    }
    if (natural(player, attacker)) {
      fire(player, attacker, player.location(), false, new Load(draw));
    }
  }

  /** A living attacker other than the player that no farm raised: the only hits that load the throw. */
  private static boolean natural(PlayerRef player, @Nullable LivingRef attacker) {
    return attacker != null && !attacker.uuid().equals(player.uuid()) && !Mutations.farmed(player, attacker);
  }

  /** A loaded throw leaves the hand: the charges ride the trident. */
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(ProjectileLaunchEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.projectile());
    Draw draw = player == null ? null : draws.get(player.uuid());
    if (draw == null) {
      return;
    }
    long now = System.currentTimeMillis();
    int charges = draw.holds(now, getConfig().chargeExpireMillis) ? draw.charges : 0;
    draw.charges = 0;
    int level = getActiveLevel(player);
    if (charges <= 0 || level <= 0) {
      return;
    }
    loaded.values().removeIf((Loaded throwing) -> now - throwing.at() > getConfig().flightMillis);
    loaded.put(e.projectile().uuid(), new Loaded(player.uuid(), charges, level, now));
    trail(player, e.projectile(), charges);
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void hit(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof ProjectileRef trident) || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    Loaded throwing = loaded.remove(trident.uuid());
    PlayerRef player = SeaborneKit.thrower(trident);
    if (throwing == null || player == null || !player.uuid().equals(throwing.owner())) {
      return;
    }
    fire(player, target, target.location(), Mutations.farmed(player, target), new Strike(e, throwing));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Load load = context(Load.class);
    if (load != null) {
      int cap = byLevel(getConfig().chargesByLevel, use.level());
      load.draw().charges = Math.min(cap, load.draw().charges + 1);
      loadCue(player, load.draw().charges, cap);
      return Outcome.QUIET;
    }
    Strike strike = context(Strike.class);
    LivingRef target = use.target();
    if (strike == null || target == null) {
      return Outcome.MISSED;
    }
    Loaded throwing = strike.throwing();
    double bonus = byLevel(getConfig().damagePerChargeByLevel, throwing.level()) * throwing.charges();
    strike.hit().setDamage(strike.hit().damage() * (1D + bonus));
    boolean bolted = bolt(player, target);
    if (throwing.level() >= getConfig().knockdownLevel && throwing.charges() >= getConfig().knockdownCharges) {
      knockDown(player, target);
    }
    hitCue(player, target, throwing.charges(), bolted);
    return Outcome.QUIET;
  }

  /** Storm Strike's bolt as if in rain on mobs; on players only where the thrower is really wet and Storm Strike may strike them. */
  private static boolean bolt(PlayerRef player, LivingRef target) {
    if (target instanceof PlayerRef) {
      SeaborneStormStrike storm = SeaborneKit.storm();
      return storm != null && SeaborneWet.isWet(player) && storm.strike(player, target, 1D, SeaborneStormStrike.Flags.NONE);
    }
    return SeaborneKit.bolt(player, target, SeaborneKit.stormDamage(player));
  }

  private void knockDown(PlayerRef player, LivingRef target) {
    if (!canDamageTarget(player, target) || isProtectedFriendly(player, target)) {
      return;
    }
    if (!(target instanceof PlayerRef)) {
      target.addEffect(EffectInstance.of(SLOWNESS, getConfig().knockdownTicks, getConfig().mobSlowAmplifier));
      return;
    }
    long now = System.currentTimeMillis();
    Map<UUID, Long> slowed = slowedAt.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    slowed.values().removeIf((Long at) -> now - at >= getConfig().playerSlowGapMillis);
    if (slowed.putIfAbsent(target.uuid(), now) == null) {
      target.addEffect(EffectInstance.of(SLOWNESS, getConfig().knockdownTicks, getConfig().playerSlowAmplifier));
    }
  }

  private static boolean drawn(PlayerRef player) {
    return !player.isBlocking() && player.isHandRaised() && SeaborneKit.TRIDENT.equals(player.activeItem().type());
  }

  /** A blue ripple runs up the trident as a charge loads; the shield's own clank is the block sound. */
  private void loadCue(PlayerRef player, int charges, int cap) {
    Loc hand = FxAnchors.hand(player, Hand.MAIN_HAND);
    cue(hand, new FxCue(SeaborneDeclarations.Cues.TRIDENT_GUARD, FxArgs.builder().flag("load", true)
            .integer("charges", charges).integer("cap", cap).vector("direction", player.location().direction()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.dust(SkillMaterial.SEABORNE_WATER, 0.7F), 3 + charges * 2, 0D, 0.3D, 0D, 0.08D, 0D)
            .particle(Particles.dust(SkillMaterial.BLOCKING_GLASS, 0.6F), charges, 0D, 0D, 0D, 0.1D, 0D));
  }

  /** The loaded trident trails sparks for its flight. */
  private void trail(PlayerRef player, ProjectileRef trident, int charges) {
    int ticks = getConfig().trailTicks;
    cue(trident, new FxCue(SeaborneDeclarations.Cues.TRIDENT_GUARD, FxArgs.builder().flag("trail", true)
            .integer("charges", charges).integer("ticks", ticks).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> timeline(trident, FxKind.AESTHETIC, player).duration(ticks).priority(FxPriority.TRAIL)
            .cullRadius(48D).frame((FxEmitter spark, int tick, double progress) -> spark
                .particle(Particles.ELECTRIC_SPARK, 1, 0D, 0D, 0D, 0.05D, 0D)
                .particle(Particles.dust(SkillMaterial.SEABORNE_WATER, 0.6F), 1, 0D, 0D, 0D, 0.05D, 0D))
            .start());
  }

  /** The loaded throw lands: a ring of blue sparks at the creature's feet under the bolt. */
  private void hitCue(PlayerRef player, LivingRef target, int charges, boolean bolted) {
    cue(target.location(), new FxCue(SeaborneDeclarations.Cues.TRIDENT_GUARD, FxArgs.builder().flag("hit", true)
            .integer("charges", charges).flag("bolt", bolted).number("height", target.height()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.ELECTRIC_SPARK, 6 + charges * 2, 0D, target.height() * 0.5D, 0D, 0.3D, 0.05D)
            .particle(Particles.dust(SkillMaterial.SEABORNE_WATER, 0.9F), 6, 0D, 0.1D, 0D, 0.5D, 0D)
            .sound(Sounds.ITEM_TRIDENT_THUNDER, 0.6F, 1.2F));
  }

  /** A player's trident draw: when it started and ended, epoch millis, and the throw it has loaded. */
  private static final class Draw {
    private long drawnAt;
    private long endedAt;
    private int charges;

    /** Whether the charges still count: the draw is up, or it ended less than {@code expire} ago. */
    private boolean holds(long now, long expire) {
      return endedAt <= 0L || now - endedAt <= expire;
    }
  }

  private record Load(Draw draw) {
  }

  private record Loaded(UUID owner, int charges, int level, long at) {
  }

  private record Strike(EntityDamageByEntityEvent hit, Loaded throwing) {
  }

  @ConfigDescription("With a shield in your off hand a drawn trident blocks like a raised shield; each hit it blocks loads the throw with more damage and a Storm Strike bolt.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most charges one draw holds at levels 1, 2 and 3.", impact = "Higher values let more blocked hits load the throw.")
    int[] chargesByLevel = {2, 3, 3};
    @ConfigDoc(value = "Extra throw damage per charge at levels 1, 2 and 3, as a share of the throw.", impact = "Higher values make loaded throws hit harder.")
    double[] damagePerChargeByLevel = {0.4D, 0.5D, 0.6D};
    @ConfigDoc(value = "How long charges last after the draw ends without a throw, in milliseconds.", impact = "Higher values keep charges longer.")
    long chargeExpireMillis = 4_000L;
    @ConfigDoc(value = "Ticks an axe hit on the guard puts the shield on cooldown, as on a raised shield.", impact = "Higher values keep the guard down longer.")
    int axeDisableTicks = 100;
    @ConfigDoc(value = "Level from which a full throw knocks down what it hits.", impact = "Lower values give the knockdown earlier.")
    int knockdownLevel = 3;
    @ConfigDoc(value = "Charges a throw needs to knock down.", impact = "Lower values knock down with fewer blocked hits.")
    int knockdownCharges = 3;
    @ConfigDoc(value = "Ticks the knockdown slows its target.", impact = "Higher values keep it slow longer.")
    int knockdownTicks = 20;
    @ConfigDoc(value = "Slowness amplifier a knocked down mob takes; 2 is Slowness III.", impact = "Higher values slow mobs harder.")
    int mobSlowAmplifier = 2;
    @ConfigDoc(value = "Slowness amplifier a knocked down player takes; 0 is Slowness I.", impact = "Higher values slow players harder.")
    int playerSlowAmplifier = 0;
    @ConfigDoc(value = "Shortest time between two knockdowns on one player, in milliseconds.", impact = "Lower values slow the same player more often.")
    long playerSlowGapMillis = 8_000L;
    @ConfigDoc(value = "How long a loaded throw is remembered in flight, in milliseconds.", impact = "Higher values let very long throws still land loaded.")
    long flightMillis = 10_000L;
    @ConfigDoc(value = "Ticks the spark trail follows a loaded throw.", impact = "Visual only.")
    int trailTicks = 40;
  }
}
