package art.arcane.adapt.content.adaptation.kinetics.upgraded;

import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.kinetics.KineticsLanceSpeed;
import java.util.UUID;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ContentIds;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.LingeringSound;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsChargeLance;
import art.arcane.adapt.content.adaptation.kinetics.KineticsImpalePin;
import art.arcane.adapt.content.adaptation.kinetics.KineticsPin;
import art.arcane.adapt.content.adaptation.kinetics.KineticsReach;
import art.arcane.adapt.content.adaptation.kinetics.KineticsStride;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerInventorySlotChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.mutation.pairs.MountPace;
import art.arcane.adapt.platform.entity.EntityRef;

/**
 * Charge Lance, Phalanx Reach and Impale Pin fused: a held spear reaches farther, every spear hit gains damage from
 * your running speed, and it pins the target with slowness. Where spears do not exist the trident is the lance.
 */
public class Lancer extends SkillUpgrade<Lancer.Config> {
  public static final Id ID = Id.adapt("kinetics/upgrade/lancer");

  private final KineticsReach reach = new KineticsReach(this);
  private final KineticsStride stride = new KineticsStride(playerState());
  private final MountPace pace = new MountPace(playerState());
  private final KineticsPin pin = new KineticsPin(this);
  private final Cooldowns pinCooldowns = cooldowns();
  private final Map<UUID, Long> chargedUntil = playerState();
  private Boolean spears;
  private static final List<HitListener> HIT_LISTENERS = new CopyOnWriteArrayList<>();

  private static final List<PlatformNeed> SPEARS = List.of(PlatformNeed.item("iron_spear"));

  public Lancer() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(ContentIds.itemOr(Id.minecraft("iron_spear"), Id.minecraft("trident")));
    setInterval(2000);
    pulseOwners(this::getInterval,
        (PlayerRef p) -> reconcile(p, p.inventory().mainHand()));
    pulseOwners(() -> 500L, KineticsLanceSpeed::hasGrants, (UUID id) -> MotionGrant.live(),
        (PlayerRef p) -> KineticsLanceSpeed.grant(p, ID, getActiveLevel(p)));
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    PlayerRef p = player.player();
    reconcile(p, p.inventory().mainHand());
  }

  @Override
  public void unregister() {
    stride.clear();
    KineticsLanceSpeed.withdraw(ID);
    super.unregister();
  }

  @Override
  public void onTick() {
    pinCooldowns.clearExpired((long) getConfig().pinCooldownMillis);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getReach(level), 2), 1);
    statLore(v, Format.pc(getBonusCap(level), 0), 2);
    statLore(v, Format.duration(getPinTicks(level) * 50D, 1), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    PlayerRef p = e.player();
    reconcile(p, p.inventory().item(e.newSlot()));
  }

  // Swaps, drops and clicks change the main hand without a held-slot event; reconcile once the hand has settled.
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerSwapHandItemsEvent e) {
    reconcileNextTick(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDropItemEvent e) {
    reconcileNextTick(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInventorySlotChangeEvent e) {
    if (e.slot() == e.player().inventory().heldSlot()) {
      reconcileNextTick(e.player());
    }
  }

  private void reconcileNextTick(PlayerRef p) {
    AdaptApi.scheduler().runEntity(p, () -> reconcile(p, p.inventory().mainHand()), 1L);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    boolean lancing = hasActiveAdaptation(p) && isLance(p.inventory().mainHand());
    stride.track(e, p.vehicle() == null && lancing);
    if (lancing) {
      pace.sample(p);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    stride.forget(e.player().uuid());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = resolveMeleeContext(e, this::isLance);
    if (combat == null) {
      return;
    }

    PlayerRef p = combat.attacker();
    int level = combat.level();
    double speed = KineticsLanceSpeed.speed(p, stride.speed(p));
    double bonus = takeCharge(p) ? getBonusCap(level) : KineticsChargeLance.chargeBonus(speed, getConfig().minSpeed,
        getSpeedDamageFactor(level), getBonusCap(level));
    if (bonus > 0D) {
      e.setDamage(e.damage() * (1D + bonus));
      addStat(p, "kinetics.lancer.charges", 1);
    }

    LivingRef target = combat.target();
    pinAt(p, target, level);
    cue(p, MutationCue.FIGHT);
    for (HitListener listener : HIT_LISTENERS) {
      listener.hit(p, target, speed, e.damage());
    }
  }

  private void pinAt(PlayerRef p, LivingRef target, int level) {
    long cooldownMillis = (long) getConfig().pinCooldownMillis;
    if (pinCooldowns.isReady(target.uuid(), cooldownMillis)) {
      pinCooldowns.mark(target.uuid());
      int ticks = getPinTicks(level);
      pin.pin(p, target, ticks, getPinTier(level));
      LingeringSound lingering = linger(target);
      AdaptApi.scheduler().runEntity(target, lingering::stop, ticks);
    }
  }

  /** One finished Lancer spear hit: speed in blocks per tick and the damage after Lancer's bonus. */
  @FunctionalInterface
  public interface HitListener {
    void hit(PlayerRef player, LivingRef target, double speed, double damage);
  }

  /** Runs after every Lancer spear hit, its pin included. */
  public static Subscription onLanceHit(HitListener listener) {
    HIT_LISTENERS.add(listener);
    return () -> HIT_LISTENERS.remove(listener);
  }

  /** Lancer's own pin on {@code target} at the player's level, inside its per-target recharge; nothing without Lancer. */
  public void pin(PlayerRef player, LivingRef target) {
    int level = getActiveLevel(player);
    if (level > 0 && target != null && target.isValid() && !target.isDead() && canDamageTarget(player, target)) {
      pinAt(player, target, level);
    }
  }

  /** The player's next Lancer spear hit scores at its speed cap. */
  public void chargeAtCap(PlayerRef player) {
    chargedUntil.put(player.uuid(), Long.MAX_VALUE);
  }

  /** The player's next spear thrust within {@code windowMillis} counts as a full Lancer charge. */
  public void creditCharge(PlayerRef player, long windowMillis) {
    if (windowMillis > 0L) {
      chargedUntil.put(player.uuid(), System.currentTimeMillis() + windowMillis);
    }
  }

  private boolean takeCharge(PlayerRef p) {
    Long until = chargedUntil.remove(p.uuid());
    return until != null && System.currentTimeMillis() <= until;
  }

  /** Whether a spear hit by the player now would earn Lancer's speed bonus, on foot or mounted. */
  public boolean speedBonusActive(PlayerRef p) {
    int level = getActiveLevel(p);
    if (level <= 0 || !isLance(p.inventory().mainHand())) {
      return false;
    }
    Long until = chargedUntil.get(p.uuid());
    if (until != null && System.currentTimeMillis() <= until) {
      return true;
    }
    EntityRef mount = p.vehicle();
    double tracked = mount == null ? stride.speed(p) : pace.speed(p, mount);
    return KineticsChargeLance.chargeBonus(KineticsLanceSpeed.peek(p, tracked), getConfig().minSpeed,
        getSpeedDamageFactor(level), getBonusCap(level)) > 0D;
  }

  private void reconcile(PlayerRef p, ItemRef mainHand) {
    reach.reconcile(p, isLance(mainHand), getReach(getActiveLevel(p)));
  }

  /** A spear, or a trident on versions without spears. */
  public boolean isLance(ItemRef item) {
    if (spears == null) {
      spears = PlatformNeed.usable(SPEARS);
    }
    return spears ? ItemKinds.isSpear(item) : ItemKinds.isTrident(item);
  }

  double getReach(int level) {
    return getConfig().reachBase + (level * getConfig().reachPerLevel);
  }

  double getSpeedDamageFactor(int level) {
    return getConfig().speedDamageFactorBase + (level * getConfig().speedDamageFactorPerLevel);
  }

  public double getBonusCap(int level) {
    return getConfig().bonusCapBase + (level * getConfig().bonusCapPerLevel);
  }

  public int getPinTicks(int level) {
    return KineticsImpalePin.durationTicks(getConfig().pinTicksBase, getConfig().pinTicksPerLevel, level);
  }

  public int getPinTier(int level) {
    return KineticsImpalePin.slowTier(getConfig().pinTierBase, getConfig().pinTierPerLevel, level);
  }

  @ConfigDescription("A held spear, or trident where spears do not exist, reaches farther; its hits gain damage from your speed and pin the target.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Extra reach in blocks while holding a spear, before level scaling.", impact = "Higher values let spear hits land from farther away.")
    double reachBase = 1.0;
    @ConfigDoc(value = "Extra reach in blocks added per level.", impact = "Higher values reward higher levels more.")
    double reachPerLevel = 0.5;
    @ConfigDoc(value = "Horizontal speed in blocks per tick a hit needs before speed adds damage.", impact = "Lower values let slower hits gain the bonus.")
    double minSpeed = 0.12;
    @ConfigDoc(value = "Bonus damage fraction per block per tick of speed, before level scaling.", impact = "Higher values make fast hits stronger.")
    double speedDamageFactorBase = 1.2;
    @ConfigDoc(value = "Bonus damage fraction per block per tick of speed added per level.", impact = "Higher values reward higher levels more.")
    double speedDamageFactorPerLevel = 0.4;
    @ConfigDoc(value = "Largest speed bonus damage fraction before level scaling.", impact = "Higher values raise the ceiling on fast hits.")
    double bonusCapBase = 0.75;
    @ConfigDoc(value = "Largest speed bonus damage fraction added per level.", impact = "Higher values raise the ceiling at higher levels.")
    double bonusCapPerLevel = 0.25;
    @ConfigDoc(value = "Pin slowness duration before level scaling, in ticks.", impact = "Higher values keep targets pinned longer.")
    double pinTicksBase = 30;
    @ConfigDoc(value = "Pin slowness duration added per level, in ticks.", impact = "Higher values keep targets pinned longer at higher levels.")
    double pinTicksPerLevel = 15;
    @ConfigDoc(value = "Pin slowness amplifier before level scaling.", impact = "Higher values slow pinned targets more.")
    double pinTierBase = 0;
    @ConfigDoc(value = "Pin slowness amplifier added per level, rounded.", impact = "Higher values slow pinned targets more at higher levels.")
    double pinTierPerLevel = 0.7;
    @ConfigDoc(value = "Time before the same target can be pinned again, in milliseconds.", impact = "Higher values stop a target being held in place.")
    double pinCooldownMillis = 2500;
  }
}
