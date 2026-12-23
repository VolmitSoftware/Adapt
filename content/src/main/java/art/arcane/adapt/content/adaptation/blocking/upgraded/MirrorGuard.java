package art.arcane.adapt.content.adaptation.blocking.upgraded;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingPerfectGuard;
import art.arcane.adapt.content.adaptation.blocking.BlockingPreferences;
import art.arcane.adapt.content.adaptation.blocking.BlockingRetaliation;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Perfect Guard, Mirror Block and Counter Guard fused: a shield raised just before a hit negates it, then a
 * projectile flies back at its shooter and a melee hit is dealt back to the attacker.
 */
public class MirrorGuard extends SkillUpgrade<MirrorGuard.Config> {
  public static final Id ID = Id.adapt("blocking/upgrade/mirror_guard");
  /** Ticks from the parry to the melee return landing, the tick the glass streak reaches the attacker. */
  static final long RETURN_TICKS = 2;
  private static final Id GLASS = Id.minecraft("light_blue_stained_glass");

  /** Shield raise times, from right clicks and from {@link #raisedAt}; one map because only one Mirror Guard runs. */
  private static final Map<UUID, Long> RAISES = new ConcurrentHashMap<>();
  private static final List<BiConsumer<PlayerRef, EntityDamageByEntityEvent>> CANCEL_LISTENERS = new CopyOnWriteArrayList<>();
  private static final List<BiConsumer<PlayerRef, EntityDamageByEntityEvent>> BLOCKED_LISTENERS = new CopyOnWriteArrayList<>();
  private static final List<ReflectListener> REFLECT_LISTENERS = new CopyOnWriteArrayList<>();
  private static final List<Consumer<PlayerRef>> NEGATE_LISTENERS = new CopyOnWriteArrayList<>();
  private final BlockingParry parry = new BlockingParry(this, RAISES);
  private final BlockingMirror mirror = new BlockingMirror(this, "mirror-guard-damage-factor", this::reflected);
  private final BlockingRetaliation retaliation = new BlockingRetaliation(this);
  private final Cooldowns cooldowns = cooldowns();

  public MirrorGuard() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("light_weighted_pressure_plate"));
  }

  @Override
  protected void onRuntimeActivated() {
    mirror.activate();
    retaliation.activate();
  }

  @Override
  public void unregister() {
    mirror.close();
    retaliation.close();
    RAISES.clear();
    super.unregister();
  }

  /** Scales the melee hit a timed block deals back; listeners chain, each getting the last one's damage. */
  @FunctionalInterface
  public interface ReflectListener {
    double reflected(PlayerRef guard, LivingRef attacker, double damage);
  }

  /** Hears each hit Mirror Guard's timed raise cancels, melee or projectile. */
  public static Subscription onCancel(BiConsumer<PlayerRef, EntityDamageByEntityEvent> listener) {
    return add(CANCEL_LISTENERS, listener);
  }

  /**
   * Hears each melee or projectile hit from a living attacker that a raised shield fully stops: a vanilla block, Mirror
   * Guard's cancel, or {@link #notifyBlocked}. A shield on its last durability point does not count.
   */
  public static Subscription onBlocked(BiConsumer<PlayerRef, EntityDamageByEntityEvent> listener) {
    return add(BLOCKED_LISTENERS, listener);
  }

  /** Lets a listener scale the melee hit a timed block deals back; Mirror Guard's cooldown is unchanged. */
  public static Subscription onReflect(MirrorGuard.ReflectListener listener) {
    return add(REFLECT_LISTENERS, listener);
  }

  /** Hears each hit a real Mirror Guard timed raise negates; hits other abilities hand to {@link #blocked} do not count. */
  public static Subscription onNegate(Consumer<PlayerRef> listener) {
    return add(NEGATE_LISTENERS, listener);
  }

  private static <T> Subscription add(List<T> listeners, T listener) {
    listeners.add(listener);
    return () -> listeners.remove(listener);
  }

  /**
   * Reports a shield raise at {@code tick}, read as epoch milliseconds, so Mirror Guard's timing window runs from it as
   * from a right click.
   */
  public static void raisedAt(PlayerRef player, long tick) {
    RAISES.put(player.uuid(), tick);
  }

  /** Tells the {@link #onBlocked} listeners that {@code defender} fully stopped {@code hit}, under their rules. */
  public static void notifyBlocked(PlayerRef defender, EntityDamageByEntityEvent hit) {
    if (BlockingParry.attacker(hit.damager()) == null) {
      return;
    }
    ItemRef shield = BlockingShields.preferred(defender);
    if (BlockingShields.isShield(shield) && !shield.isUnbreakable() && shield.maxDamage() - shield.damage() <= 1) {
      return;
    }
    for (BiConsumer<PlayerRef, EntityDamageByEntityEvent> listener : BLOCKED_LISTENERS) {
      listener.accept(defender, hit);
    }
  }

  /** Mirror Guard's timing window at the player's level, 0 when the player does not hold it. */
  public long windowMillis(PlayerRef player) {
    int level = getActiveLevel(player);
    return level <= 0 ? 0L : getWindowMillis(level);
  }

  /**
   * Runs Mirror Guard's return for a hit another ability blocked, at the defender's level, and starts Mirror Guard's
   * cooldown; nothing while it cools down or for a player who does not hold it.
   */
  public void blocked(PlayerRef defender, EntityDamageByEntityEvent hit) {
    int level = getActiveLevel(defender);
    long cooldownMillis = getCooldownMillis(level);
    if (level <= 0 || !cooldowns.isReady(defender.uuid(), cooldownMillis)) {
      return;
    }
    long now = System.currentTimeMillis();
    cooldowns.mark(defender.uuid(), cooldownMillis);
    HudStatus.cooldown(defender.uuid(), this, now, cooldownMillis);
    reflect(defender, hit, getReflectShare(level));
  }

  /**
   * Negates {@code hit} and sends it back without starting Mirror Guard's cooldown: a projectile flies back at its
   * shooter, a melee hit deals {@code share} of itself to the attacker. A player attacker is negated but not answered
   * when the defender turned player returns off. True once the hit is negated.
   */
  public boolean reflect(PlayerRef defender, EntityDamageByEntityEvent hit, double share) {
    double damage = hit.damage();
    hit.setCancelled(true);
    LivingRef attacker = BlockingParry.attacker(hit.damager());
    if (attacker instanceof PlayerRef && !preferenceEnabled(defender, BlockingPreferences.PLAYERS)) {
      return true;
    }

    if (hit.damager() instanceof ProjectileRef projectile) {
      if (mirror.accepting() && !BlockingMirror.reflected(projectile)) {
        mirror.reflect(defender, projectile, new BlockingMirror.Shot(getConfig().reflectVelocityFactor, share,
            getCooldownMillis(getActiveLevel(defender)), getConfig().minReflectedVelocitySquared,
            getConfig().fallbackReflectedSpeed));
      }
      return true;
    }

    if (attacker != null && retaliation.accepting()) {
      double returned = damage * share;
      for (ReflectListener listener : REFLECT_LISTENERS) {
        returned = Math.max(0D, listener.reflected(defender, attacker, returned));
      }
      Loc contact = FxAnchors.contact(attacker, defender.location());
      returnFlash(defender, FxArgs.builder().vector("dir", GuardFx.level(defender)).flag("melee", true)
          .vector("contact", contact.position()).build(), contact);
      retaliation.strike(defender, attacker, returned, RETURN_TICKS, () -> {
      }, (Loc attackerLocation) -> addStat(defender, "blocking.mirror-guard.hits-reflected", 1));
    }
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    RAISES.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void fullBlock(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef defender && e.damage() > 0D && BlockingShields.blocker(this, e) != null
        && e.blockedDamage() >= e.damage() - 1.0E-9D) {
      notifyBlocked(defender, e);
    }
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, BlockingPreferences.PLAYERS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getWindowMillis(level), 2), 1);
    statLore(v, Format.pc(getReflectShare(level), 0), 2);
    statLore(v, TextFormat.RED, "* ", Format.duration(getCooldownMillis(level), 1), 3);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    parry.raise(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (retaliation.consume(e.damager(), e.entity())) {
      return;
    }

    if (e.damager() instanceof ProjectileRef projectile) {
      mirror.applyReflectedDamage(e, projectile);
    }

    if (!(e.entity() instanceof PlayerRef defender)) {
      return;
    }

    int level = getActiveLevel(defender);
    if (level <= 0 || !BlockingShields.held(this, defender)) {
      return;
    }

    long now = System.currentTimeMillis();
    long cooldownMillis = getCooldownMillis(level);
    if (!parry.timed(defender, getWindowMillis(level), now) || !cooldowns.isReady(defender.uuid(), cooldownMillis)
        || !BlockingParry.faces(defender, e.damager(), getConfig().minFacingAlignment)) {
      return;
    }

    parry.consume(defender);
    cooldowns.mark(defender.uuid(), cooldownMillis);
    HudStatus.cooldown(defender.uuid(), this, now, cooldownMillis);
    BlockingPerfectGuard.parryFlash(this, defender);
    xpFromAttacker(defender, e.damager(), getConfig().xpOnNegate);
    addStat(defender, "blocking.mirror-guard.hits-negated", 1);
    reflect(defender, e, getReflectShare(level));
    for (Consumer<PlayerRef> listener : NEGATE_LISTENERS) {
      listener.accept(defender);
    }
    for (BiConsumer<PlayerRef, EntityDamageByEntityEvent> listener : CANCEL_LISTENERS) {
      listener.accept(defender, e);
    }
    notifyBlocked(defender, e);
  }

  private void reflected(PlayerRef defender, BlockingMirror.Reflection reflection) {
    returnFlash(defender, FxArgs.builder().vector("dir", GuardFx.level(defender)).flag("shot", true).build(), null);
    addStat(defender, "blocking.mirror-guard.hits-reflected", 1);
  }

  /**
   * The mirror sweep on the parry face; a melee return adds its glass streak to {@code contact}. Clients without cues
   * see glass cracks at the contact for a melee return and the vanilla arrow for a shot.
   */
  private void returnFlash(PlayerRef defender, FxArgs args, Loc contact) {
    GuardFx.cue(this, (EntityRef) defender, BlockingDeclarations.CUE_MIRROR_GUARD, args, FxPriority.COMBAT, defender,
        (FxEmitter emitter) -> {
          if (contact != null) {
            Loc feet = defender.location();
            emitter.particle(GuardFx.crack(GLASS), 4, contact.x() - feet.x(), contact.y() - feet.y(), contact.z() - feet.z(),
                0.2D, 0.05D);
          }
        });
  }

  long getWindowMillis(int level) {
    return (long) (getConfig().windowMillisBase + (level * getConfig().windowMillisPerLevel));
  }

  public double getReflectShare(int level) {
    return getConfig().reflectShareBase + (level * getConfig().reflectSharePerLevel);
  }

  long getCooldownMillis(int level) {
    return (long) Math.max(getConfig().minimumCooldownMillis,
        getConfig().cooldownMillisBase - (level * getConfig().cooldownMillisPerLevel));
  }

  @ConfigDescription("A shield raised just before a hit negates it and sends it back, melee or projectile.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Timing window before level scaling, in milliseconds.", impact = "Higher values make the timed block easier to land.")
    double windowMillisBase = 250;
    @ConfigDoc(value = "Timing window added per level, in milliseconds.", impact = "Higher values widen the window at higher levels.")
    double windowMillisPerLevel = 100;
    @ConfigDoc(value = "Lowest dot product between your view and the attacker's direction that still counts as facing it.", impact = "Higher values require the attacker to be more directly in front of you.")
    double minFacingAlignment = 0.15;
    @ConfigDoc(value = "Share of the negated hit sent back before level scaling.", impact = "Higher values make reflected hits stronger.")
    double reflectShareBase = 0.6;
    @ConfigDoc(value = "Share of the negated hit sent back, added per level.", impact = "Higher values reward higher levels more.")
    double reflectSharePerLevel = 0.2;
    @ConfigDoc(value = "Speed of a reflected projectile relative to its incoming speed.", impact = "Higher values send projectiles back faster.")
    double reflectVelocityFactor = 1.0;
    @ConfigDoc(value = "Squared speed under which a reflected projectile is relaunched along your view instead.", impact = "Higher values relaunch more slow projectiles along your view.")
    double minReflectedVelocitySquared = 0.08;
    @ConfigDoc(value = "Speed of a projectile relaunched along your view.", impact = "Higher values send slow projectiles back faster.")
    double fallbackReflectedSpeed = 1.2;
    @ConfigDoc(value = "Cooldown before level scaling, in milliseconds.", impact = "Higher values make timed blocks rarer.")
    double cooldownMillisBase = 3000;
    @ConfigDoc(value = "Cooldown removed per level, in milliseconds.", impact = "Higher values let higher levels guard more often.")
    double cooldownMillisPerLevel = 500;
    @ConfigDoc(value = "Shortest cooldown at any level, in milliseconds.", impact = "Lower values allow more frequent timed blocks.")
    double minimumCooldownMillis = 1000;
    @ConfigDoc(value = "Skill XP for each negated hit.", impact = "Higher values reward timed blocks.")
    double xpOnNegate = 16;
  }
}
