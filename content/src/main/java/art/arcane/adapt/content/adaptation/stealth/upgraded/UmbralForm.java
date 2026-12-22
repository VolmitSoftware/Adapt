package art.arcane.adapt.content.adaptation.stealth.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthArmorLayer;
import art.arcane.adapt.content.adaptation.stealth.SneakSpeed;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.StealthSpeed;
import art.arcane.adapt.content.adaptation.stealth.StealthVeil;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * Shadowmeld, Ghost's Armor and Sneak Speed fused: sneaking while nothing nearby can see you makes you invisible,
 * lets you sneak at full walking speed, and builds an armor layer that the next hit breaks.
 */
public class UmbralForm extends SkillUpgrade<UmbralForm.Config> {
  public static final Id ID = Id.adapt("stealth/upgrade/umbral_form");

  private static final String SLOT_SNEAK = "sneak";
  /** Bridges post a fresh event object per priority, so the spared hit is matched by its dispatch id. */
  private static final long NO_HIT = -1L;
  private static final Map<Id, Predicate<PlayerRef>> WALKING = new ConcurrentHashMap<>();
  private static final Map<Id, BiPredicate<PlayerRef, Posture>> POSTURES = new ConcurrentHashMap<>();
  private static final List<Predicate<PlayerRef>> BREAK_KEEPS = new CopyOnWriteArrayList<>();

  private final Map<UUID, Umbra> umbrae = new ConcurrentHashMap<>();
  private final Map<UUID, Double> movingRanges = new ConcurrentHashMap<>();

  public UmbralForm() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("black_stained_glass"));
    setInterval(250);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getMaxArmor(level), 0), 1);
    statLore(v, Format.f(getArmorPerPulse(level), 1), 2);
    statLore(v, Format.f(getConfig().watchRadius, 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (e.isSneaking() && getActiveLevel(player) > 0) {
      umbra(player);
      return;
    }

    Umbra umbra = umbrae.get(player.uuid());
    if (umbra != null && !umbra.forced() && !movingRanges.containsKey(player.uuid()) && !walkingAllowed(player)) {
      emerge(umbra);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef player && !StealthCore.isQuietHit(player.uuid(), e.entity().uuid())) {
      Umbra umbra = umbrae.get(player.uuid());
      if (umbra != null) {
        umbra.forcedUntil = 0L;
        AdaptApi.scheduler().runEntity(player, () -> emerge(umbra));
      }
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.damage() <= 0D || e.finalDamage() <= 0D) {
      return;
    }

    Umbra umbra = umbrae.get(player.uuid());
    if (umbra == null) {
      return;
    }

    if (umbra.spared == e.dispatchId()) {
      umbra.spared = NO_HIT;
    } else {
      umbra.forcedUntil = 0L;
      emerge(umbra);
    }
    double stored = StealthArmorLayer.clampArmor(umbra.armor);
    if (StealthArmorLayer.bypassesArmor(e) || !StealthArmorLayer.isConsumableCharge(stored)) {
      return;
    }

    StealthArmorLayer.clear(this, player);
    cue(player.location().add(0, 1.0D, 0), FxCue.of(StealthDeclarations.cue("umbral_trail")), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.SMOKE, 1, 0.08D));
    umbra.armor = 0D;
    addStat(player, "stealth.umbral-form.layers-broken", 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    movingRanges.remove(e.player().uuid());
    Umbra umbra = umbrae.remove(e.player().uuid());
    if (umbra != null) {
      umbra.forcedUntil = 0L;
      emerge(umbra);
      StealthArmorLayer.clear(this, umbra.player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    Umbra umbra = umbrae.get(e.player().uuid());
    if (umbra != null) {
      umbra.forcedUntil = 0L;
      emerge(umbra);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    Umbra umbra = umbrae.get(e.player().uuid());
    if (umbra != null) {
      umbra.forcedUntil = 0L;
      emerge(umbra);
    }
  }

  @Override
  public void onTick() {
    for (Umbra umbra : umbrae.values()) {
      if (!AdaptApi.scheduler().runEntity(umbra.player, () -> pulse(umbra))) {
        umbrae.remove(umbra.player.uuid(), umbra);
      }
    }
  }

  @Override
  public void unregister() {
    for (Umbra umbra : umbrae.values()) {
      AdaptApi.scheduler().runEntity(umbra.player, () -> {
        umbra.forcedUntil = 0L;
        emerge(umbra);
        StealthArmorLayer.clear(this, umbra.player);
      });
    }
    umbrae.clear();
    movingRanges.clear();
    super.unregister();
  }

  /**
   * Umbral Form's invisibility for {@code ticks} even while seen, sneaking or not; attacking and taking damage still end
   * it. Works at level 1 for a player without the upgrade. False when the player is offline.
   */
  public boolean cloak(PlayerRef player, int ticks) {
    if (player == null || ticks <= 0 || !player.isOnline()) {
      return false;
    }
    Umbra umbra = umbra(player);
    umbra.forcedUntil = Math.max(umbra.forcedUntil, AdaptApi.clock().millis() + (ticks * 50L));
    veil(umbra);
    return true;
  }

  /** Starts the veil now for {@code ticks}, skipping the watcher check; attacking and damage still end it. */
  public void vanish(PlayerRef player, int ticks) {
    cloak(player, ticks);
  }

  /** {@link #cloak} that also builds the armor layer each pulse it lasts, starting now, even when not sneaking. */
  public void grant(PlayerRef player, int ticks) {
    if (cloak(player, ticks)) {
      Umbra umbra = umbrae.get(player.uuid());
      umbra.armoring = true;
      charge(umbra, levelOf(player));
    }
  }

  /** True while Umbral Form's invisibility is on the player. */
  public boolean hidden(PlayerRef player) {
    Umbra umbra = player == null ? null : umbrae.get(player.uuid());
    return umbra != null && umbra.veiled;
  }

  /** True while Umbral Form counts the player unseen: invisible, or kept unseen by a posture contributor. */
  public boolean cloaked(PlayerRef p) {
    Umbra umbra = p == null ? null : umbrae.get(p.uuid());
    return umbra != null && (umbra.veiled || umbra.unseen);
  }

  public boolean active(PlayerRef p) {
    return hidden(p);
  }

  /** Keeps the standing invisibility {@code millis} longer, never past the configured extension cap from now. */
  public boolean extend(PlayerRef p, long millis) {
    Umbra umbra = p == null ? null : umbrae.get(p.uuid());
    if (umbra == null || !umbra.veiled || millis <= 0L) {
      return false;
    }
    long now = AdaptApi.clock().millis();
    umbra.forcedUntil = Math.min(Math.max(umbra.forcedUntil, now) + millis, now + getConfig().maxExtensionMillis);
    return true;
  }

  /** Adds to the armor layer up to its maximum, sneaking or not; returns the new amount. */
  public double addArmor(PlayerRef player, double points) {
    Umbra umbra = umbra(player);
    umbra.armor = StealthArmorLayer.charge(this, player, umbra.armor, maxArmor(player), Math.max(0D, points));
    return StealthArmorLayer.clampArmor(umbra.armor);
  }

  public double armor(PlayerRef player) {
    Umbra umbra = player == null ? null : umbrae.get(player.uuid());
    return umbra == null ? 0D : StealthArmorLayer.clampArmor(umbra.armor);
  }

  public double maxArmor(PlayerRef player) {
    return getMaxArmor(levelOf(player));
  }

  /** While any predicate holds, a walking (not sprinting) player stays in Umbral Form as if sneaking. */
  public static Subscription allowWalking(Id source, Predicate<PlayerRef> when) {
    WALKING.put(source, when);
    return () -> WALKING.remove(source, when);
  }

  /** Waives the sneak requirement, sprinting included, and watches {@code unseenRange} instead; 0 or less clears it. */
  public void allowMoving(UUID player, double unseenRange) {
    if (player == null) {
      return;
    }
    if (unseenRange > 0D && Double.isFinite(unseenRange)) {
      movingRanges.put(player, unseenRange);
      PlayerRef online = AdaptApi.platform().host().player(player);
      if (online != null && online.isOnline()) {
        umbra(online);
      }
    } else {
      movingRanges.remove(player);
    }
  }

  /** Block breaks by a player {@code keeps} accepts never end Umbral Form; read through {@link #keepsOnBreak}. */
  public static Subscription keepOnBreak(Predicate<PlayerRef> keeps) {
    BREAK_KEEPS.add(keeps);
    return () -> BREAK_KEEPS.remove(keeps);
  }

  /** Whether any {@link #keepOnBreak} predicate accepts a block break by {@code player}. */
  public static boolean keepsOnBreak(PlayerRef player) {
    for (Predicate<PlayerRef> keeps : BREAK_KEEPS) {
      if (keeps.test(player)) {
        return true;
      }
    }
    return false;
  }

  /** Lets a posture keep the unseen state ({@link #cloaked}) while invisibility stays sneak-only. */
  public static Subscription contributePosture(Id source, BiPredicate<PlayerRef, Posture> keepsUnseen) {
    POSTURES.put(source, keepsUnseen);
    return () -> POSTURES.remove(source, keepsUnseen);
  }

  /** Re-enters the invisibility now and spares the player from Umbral Form's break on {@code hit}. */
  public boolean restore(PlayerRef p, EntityDamageEvent hit) {
    Umbra umbra = p == null ? null : umbrae.get(p.uuid());
    if (umbra == null || hit == null || !p.isOnline()) {
      return false;
    }
    umbra.spared = hit.dispatchId();
    veil(umbra);
    return true;
  }

  private Umbra umbra(PlayerRef player) {
    return umbrae.computeIfAbsent(player.uuid(), (UUID id) -> new Umbra(player));
  }

  private int levelOf(PlayerRef player) {
    return Math.max(1, getActiveLevel(player));
  }

  private static boolean walkingAllowed(PlayerRef player) {
    for (Predicate<PlayerRef> when : WALKING.values()) {
      if (when.test(player)) {
        return true;
      }
    }
    return false;
  }

  private static boolean postureKeeps(PlayerRef player, Posture posture) {
    for (BiPredicate<PlayerRef, Posture> keeps : POSTURES.values()) {
      if (keeps.test(player, posture)) {
        return true;
      }
    }
    return false;
  }

  private void pulse(Umbra umbra) {
    PlayerRef player = umbra.player;
    int learned = getActiveLevel(player);
    boolean forced = umbra.forced();
    if (!forced) {
      umbra.armoring = false;
    }
    if (!player.isOnline() || (learned <= 0 && !forced)) {
      umbra.unseen = false;
      emerge(umbra);
      return;
    }
    int level = Math.max(1, learned);
    if (forced) {
      veil(umbra);
      if (umbra.armoring || (learned > 0 && player.isSneaking())) {
        charge(umbra, level);
      }
      return;
    }

    boolean sneaking = player.isSneaking();
    Double movingRange = sneaking ? null : movingRanges.get(player.uuid());
    boolean walking = !sneaking && !player.isSprinting() && walkingAllowed(player);
    if (sneaking || walking || movingRange != null) {
      if (!unseen(player, movingRange == null ? getConfig().watchRadius : movingRange)) {
        umbra.unseen = false;
        emerge(umbra);
        return;
      }
      umbra.unseen = true;
      veil(umbra);
      charge(umbra, level);
      return;
    }

    Posture posture = player.isSprinting() ? Posture.SPRINT : !player.isOnGround() ? Posture.JUMP : Posture.WALK;
    umbra.unseen = !POSTURES.isEmpty() && postureKeeps(player, posture) && unseen(player, getConfig().watchRadius);
    emerge(umbra);
  }

  private void veil(Umbra umbra) {
    PlayerRef player = umbra.player;
    StealthVeil.veil(player);
    if (!umbra.veiled) {
      umbra.veiled = true;
      SneakSpeed.apply(player, getId().toString(), SLOT_SNEAK, StealthSpeed.MAX_SNEAK_SCALAR);
      cue(player.location().add(0, 1.0D, 0), FxCue.of(StealthDeclarations.cue("umbral_enter")),
          FxPriority.TRANSITION, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx.particle(Particles.SMOKE, 2, 0, -0.64D, 0, 0.08D, 0.005D));
    }
  }

  private void charge(Umbra umbra, int level) {
    if (umbra != null) {
      umbra.armor = StealthArmorLayer.charge(this, umbra.player, umbra.armor, getMaxArmor(level), getArmorPerPulse(level));
    }
  }

  private boolean unseen(PlayerRef player, double radius) {
    StealthCore stealth = StealthCore.of(getSkill());
    if (stealth == null) {
      return false;
    }
    for (EntityRef entity : StealthCore.nearbyEntities(player.location(), radius,
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.uuid().equals(player.uuid()))) {
      if (entity instanceof LivingRef observer && !stealth.unseenBy(player, observer)) {
        return false;
      }
    }
    return true;
  }

  private void emerge(Umbra umbra) {
    if (!umbra.veiled) {
      return;
    }
    umbra.veiled = false;
    PlayerRef player = umbra.player;
    SneakSpeed.remove(player, getId().toString(), SLOT_SNEAK);
    if (player.isOnline()) {
      StealthVeil.unveil(player);
    }
  }

  public double getMaxArmor(int level) {
    return getConfig().maxArmorBase + (level * getConfig().maxArmorPerLevel);
  }

  public double getArmorPerPulse(int level) {
    return getConfig().armorPerPulseBase + (level * getConfig().armorPerPulsePerLevel);
  }

  public enum Posture { WALK, SPRINT, JUMP }

  private static final class Umbra {
    private final PlayerRef player;
    private volatile boolean veiled;
    private volatile boolean unseen;
    private volatile double armor;
    private volatile long forcedUntil;
    private volatile boolean armoring;
    private volatile long spared = NO_HIT;

    private Umbra(PlayerRef player) {
      this.player = player;
    }

    private boolean forced() {
      return forcedUntil > AdaptApi.clock().millis();
    }
  }

  @ConfigDescription("Unseen sneaking turns you invisible at full walking speed and builds armor the next hit breaks.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Radius checked for anything that could see you, in blocks.", impact = "Higher values make it harder to stay unseen in busy areas.")
    double watchRadius = 16;
    @ConfigDoc(value = "Largest armor layer before level scaling, in armor points.", impact = "Higher values absorb more of the next hit.")
    double maxArmorBase = 4;
    @ConfigDoc(value = "Armor layer added to the cap per level, in armor points.", impact = "Higher values reward higher levels more.")
    double maxArmorPerLevel = 4;
    @ConfigDoc(value = "Armor built per unseen pulse before level scaling.", impact = "Higher values fill the layer faster.")
    double armorPerPulseBase = 0.5;
    @ConfigDoc(value = "Armor built per pulse added per level.", impact = "Higher values fill the layer faster at higher levels.")
    double armorPerPulsePerLevel = 0.5;
    @ConfigDoc(value = "Longest an ability may extend the invisibility past now, in milliseconds.", impact = "Higher values let extensions stack longer.")
    long maxExtensionMillis = 10_000L;
  }
}
