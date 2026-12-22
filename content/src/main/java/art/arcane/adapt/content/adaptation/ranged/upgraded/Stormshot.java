package art.arcane.adapt.content.adaptation.ranged.upgraded;

import art.arcane.adapt.content.adaptation.ranged.RangedArrowRecovery;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedHeartseeker;
import art.arcane.adapt.content.adaptation.ranged.RangedPreferences;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.ranged.RangedShots;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Force Shot, Heavy Draw and Arrow Piercing fused: arrows leave faster, pierce more targets and hit harder, without the
 * speed Heavy Draw gives up. Its Quiver takes back a share of the arrows that hit.
 */
public class Stormshot extends SkillUpgrade<Stormshot.Config> {
  public static final Id ID = Id.adapt("ranged/upgrade/stormshot");

  static final long WAKE_DELAY_TICKS = 2L;
  static final double WAKE_EYE_CLEARANCE = 2D;
  static final double WAKE_MAX_LENGTH = 2D;
  static final double WAKE_MIN_LENGTH = 0.3D;

  public static final ProjectileMemo<Integer> STORM_LEVEL = ProjectileMemo.create();
  private static final ProjectileMemo<Integer> STORM_HITS = ProjectileMemo.create();
  private static final ProjectileMemo<UUID> FIRST_STRUCK = ProjectileMemo.create();
  private static final ProjectileMemo<Quiver.Kind> RETURNS = ProjectileMemo.create();
  private static final Id INFINITY = Id.minecraft("infinity");
  private final Map<UUID, Double> returnCredit = playerState();
  private final Quiver quiver;

  public Stormshot() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("spectral_arrow"));
    quiver = registerTool(new Quiver(this));
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, RangedPreferences.SHOTS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getSpeedBonus(level), 0), 1);
    statLore(v, Format.pc(getDamageBonus(level), 0), 2);
    statLore(v, getPierce(level), 3);
    statLore(v, Format.pc(getReturnShare(level), 0), 4);
    statLore(v, quiver.capacity(level), 5);
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef arrow = e.projectile();
    if (RangedHeartseeker.isSeekingProjectile(arrow) || STORM_LEVEL.has(arrow)
        || !ShotFilter.projectile(getConfig().projectiles, arrow) || !(arrow.shooter() instanceof PlayerRef player)
        || !preference(player, RangedPreferences.SHOTS).accepts(arrow)) {
      return;
    }

    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }

    RangedShots.quicken(arrow, getSpeedBonus(level));
    Fx.attachForClients(this, arrow, new FxCue(RangedFidelity.CUE_STORMSHOT, FxArgs.builder()
        .integer("level", level)
        .build()), FxKind.AESTHETIC, player);
    RangedFidelity.plain(this, arrow.location(), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter plain) -> plain.sound(Sounds.ENTITY_ARROW_SHOOT, 0.5F, 0.75F));
    AdaptApi.scheduler().runEntity(arrow, () -> plainWake(arrow, player), WAKE_DELAY_TICKS);
    RangedShots.pierce(arrow, getPierce(level));
    STORM_LEVEL.set(arrow, level);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof ProjectileRef arrow)
        || !(arrow.shooter() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target)
        || e.damage() <= 0D
        || isProtectedFriendly(player, target)) {
      return;
    }

    int level = STORM_LEVEL.getOrDefault(arrow, 0);
    if (level <= 0) {
      return;
    }

    if (!FIRST_STRUCK.has(arrow)) {
      FIRST_STRUCK.set(arrow, target.uuid());
    }
    RangedShots.strikeHeavy(e, 1D + getDamageBonus(level));
    int hits = STORM_HITS.getOrDefault(arrow, 0) + 1;
    STORM_HITS.set(arrow, hits);
    Vec3 direction = flight(arrow, target, player);
    Loc exit = exit(target, direction);
    float pitch = hitPitch(hits);
    cue(exit, new FxCue(RangedFidelity.CUE_STORMSHOT_HIT, FxArgs.builder().integer("hits", hits).vector("direction", direction)
            .vector("exit", exit.position()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.trail(Particles.CLOUD, direction.x(), direction.y(), direction.z(), 0.6D, 4)
            .burst(Particles.CRIT, 2, 0.15D).sound(Sounds.ITEM_TRIDENT_HIT, 0.5F, pitch));
    AdaptApi.scheduler().runEntity(player, () -> rewardHit(player, target));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    if (e.isCancelled() || !(e.shooter() instanceof PlayerRef player) || player.gameMode() == GameMode.CREATIVE
        || !e.consumeItem()
        || !(e.projectile() instanceof ProjectileRef arrow) || !ShotFilter.projectile(getConfig().projectiles, arrow)
        || arrow.type().equals(RangedProjectiles.TRIDENT) || RangedProjectiles.isCopy(arrow) || quiver.level(player) <= 0) {
      return;
    }
    Quiver.Kind kind = Quiver.Kind.of(e.consumable());
    if (kind == null) {
      return;
    }
    if (e.bow().enchantmentLevel(INFINITY) <= 0 && arrow.pickupRule() == ArrowPickup.ALLOWED) {
      RETURNS.set(arrow, kind);
    }
    AdaptApi.scheduler().runEntity(player, () -> quiver.restock(player, kind), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void recover(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof ProjectileRef arrow) || !RETURNS.has(arrow)
        || !(arrow.shooter() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || e.finalDamage() <= 0D) {
      return;
    }
    Quiver.Kind kind = RETURNS.get(arrow);
    RETURNS.remove(arrow);
    int level = quiver.level(player);
    if (level <= 0 || !RangedProjectiles.available(arrow) || Mutations.farmed(player, target)) {
      return;
    }
    double credit = returnCredit.getOrDefault(player.uuid(), 0D) + getReturnShare(level);
    if (credit >= 1D && quiver.store(player, kind, 1)) {
      credit -= 1D;
      RangedArrowRecovery.claim(arrow);
      RangedFidelity.flyTo(arrow.item(), target.location().add(0, target.height() * 0.5D, 0), player,
          RangedFidelity.RETURN_FLIGHT);
      addStat(player, "ranged.stormshot.arrows-returned", 1);
    }
    returnCredit.put(player.uuid(), Math.min(credit, 1D));
  }

  /** The player's Stormshot level and what it adds to an arrow, or null without Stormshot. */
  public static @Nullable Stats arrowStats(PlayerRef player) {
    Stormshot storm = AdaptApi.content().adaptation(ID).filter(Stormshot.class::isInstance).map(Stormshot.class::cast)
        .orElse(null);
    int level = storm == null || !storm.isEnabled() ? 0 : storm.getActiveLevel(player);
    return level <= 0 ? null
        : new Stats(level, storm.getSpeedBonus(level), storm.getDamageBonus(level), storm.getPierce(level));
  }

  /** Speed and damage multipliers and the extra pierce at the player's Stormshot level, or null without it. */
  public @Nullable Multipliers multipliers(PlayerRef player) {
    int level = getActiveLevel(player);
    return level <= 0 ? null : new Multipliers(1D + getSpeedBonus(level), 1D + getDamageBonus(level), getPierce(level));
  }

  /** True when {@code e} is a Stormshot arrow piercing on into a target after the first one it struck. */
  public static boolean pierceHit(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof ProjectileRef arrow) || STORM_LEVEL.getOrDefault(arrow, 0) <= 0) {
      return false;
    }
    UUID first = FIRST_STRUCK.get(arrow);
    return first != null && !first.equals(e.entity().uuid());
  }

  /** A Stormshot level and the speed, damage and pierce it gives an arrow. */
  public record Stats(int level, double speedBonus, double damageBonus, int pierce) {
    /**
     * Gives an arrow the plugin spawned this speed and pierce and marks it a Stormshot arrow, so its hits take the damage
     * bonus; an arrow that already is one is left alone.
     */
    public void apply(ProjectileRef arrow) {
      if (STORM_LEVEL.has(arrow)) {
        return;
      }
      RangedShots.quicken(arrow, speedBonus);
      RangedShots.pierce(arrow, pierce);
      STORM_LEVEL.set(arrow, level);
    }
  }

  public record Multipliers(double speed, double damage, int pierce) {
  }

  /** Gives a relaunched copy of a Stormshot arrow the original's level, hit count, Quiver return and pierce. */
  public static void carryOver(ProjectileRef from, ProjectileRef to) {
    Carry carry = Carry.of(from);
    if (carry.equals(Carry.NONE)) {
      return;
    }
    carry.apply(to);
    to.setPierceLevel(from.pierceLevel());
  }

  /** A Stormshot arrow's level, hit count and Quiver return, read off it to put on a copy that replaces it. */
  public record Carry(int level, int hits, @Nullable Quiver.Kind returns) {
    public static final Carry NONE = new Carry(0, 0, null);

    public static Carry of(ProjectileRef from) {
      return new Carry(STORM_LEVEL.getOrDefault(from, 0), STORM_HITS.getOrDefault(from, 0), RETURNS.get(from));
    }

    /** Set before the copy is added, so the launch handler sees a Stormshot arrow and does not speed it up again. */
    public void apply(ProjectileRef to) {
      if (level > 0) {
        STORM_LEVEL.set(to, level);
        STORM_HITS.set(to, hits);
      }
      if (returns != null) {
        RETURNS.set(to, returns);
      }
    }
  }

  private void rewardHit(PlayerRef player, LivingRef target) {
    if (!player.isOnline()) {
      return;
    }
    xpOn(player, target, getConfig().xpPerHit);
    addStat(player, "ranged.stormshot.hits", 1);
  }

  /**
   * The plain viewers' wake: a short pale glass streak behind the arrow once it has flown two ticks, ending at least
   * {@link #WAKE_EYE_CLEARANCE} blocks from the shooter's eye; none for a draw too weak to clear the archer.
   */
  private void plainWake(ProjectileRef arrow, PlayerRef player) {
    if (!arrow.isValid() || arrow.isInBlock() || !player.isOnline()) {
      return;
    }
    Vec3 velocity = arrow.velocity();
    double length = wakeLength(arrow.location().position(), player.eyeLocation().position());
    if (length < WAKE_MIN_LENGTH || velocity.lengthSquared() < 1.0E-6D) {
      return;
    }
    GearRigs.streak(this, arrow.location(), arrow.location().position().subtract(velocity.normalize().multiply(length)),
        GearRigs.glass(SkillMaterial.RANGED_FLETCHING), 0.06D, 6, FxKind.AESTHETIC, player, GearRigs.FALLBACK);
  }

  /** Length of the plain wake behind an arrow at {@code arrow}, kept clear of the shooter's {@code eye}. */
  static double wakeLength(Vec3 arrow, Vec3 eye) {
    return Math.min(WAKE_MAX_LENGTH, Math.sqrt(arrow.distanceSquared(eye)) - WAKE_EYE_CLEARANCE);
  }

  /** The arrow's heading as it strikes, else from the shooter to the target. */
  static Vec3 flight(ProjectileRef arrow, LivingRef target, PlayerRef player) {
    Vec3 velocity = arrow.velocity();
    if (velocity.lengthSquared() > 1.0E-6D) {
      return velocity.normalize();
    }
    Vec3 toward = target.location().position().subtract(player.location().position());
    return toward.lengthSquared() > 1.0E-6D ? toward.normalize() : new Vec3(0D, 0D, 1D);
  }

  /** The far side of {@code target} at mid-height along {@code direction}: where the punched air leaves the body. */
  static Loc exit(LivingRef target, Vec3 direction) {
    return target.location().add(0D, target.height() * 0.5D, 0D).add(direction.multiply(target.width() * 0.5D + 0.1D));
  }

  static float hitPitch(int hits) {
    return (float) Math.min(1.6D, 1.0D + 0.1D * hits);
  }

  double getSpeedBonus(int level) {
    return getConfig().speedBonusBase + (level * getConfig().speedBonusPerLevel);
  }

  public double getDamageBonus(int level) {
    return getConfig().damageBonusBase + (level * getConfig().damageBonusPerLevel);
  }

  double getReturnShare(int level) {
    return Math.max(0D, Math.min(1D, getConfig().returnShareBase + (level * getConfig().returnSharePerLevel)));
  }

  int getQuiverStacks(int level) {
    return Math.max(1, getConfig().quiverStacksBase + level);
  }

  public int getPierce(int level) {
    return Math.max(0, getConfig().pierceBase + level);
  }

  @ConfigDescription("Arrows fly faster, pierce more targets and hit harder with no speed penalty.")
  public static class Config extends SkillUpgrade.ToolConfig {
    @ConfigDoc(value = "Extra launch speed before level scaling.", impact = "Higher values make arrows leave the bow faster.")
    double speedBonusBase = 0.4;
    @ConfigDoc(value = "Extra launch speed added per level.", impact = "Higher values reward higher levels more.")
    double speedBonusPerLevel = 0.25;
    @ConfigDoc(value = "Extra arrow damage before level scaling.", impact = "Higher values make every arrow hit harder.")
    double damageBonusBase = 0.3;
    @ConfigDoc(value = "Extra arrow damage added per level.", impact = "Higher values reward higher levels more.")
    double damageBonusPerLevel = 0.3;
    @ConfigDoc(value = "Targets pierced before adding the level.", impact = "Higher values let arrows pass through more targets.")
    int pierceBase = 0;
    @ConfigDoc(value = "Skill XP for each arrow hit.", impact = "Higher values reward accurate shooting.")
    double xpPerHit = 3;
    @ConfigDoc(value = "Share of hitting arrows the Quiver takes back before level scaling.", impact = "Higher values return more arrows.")
    double returnShareBase = 0.15;
    @ConfigDoc(value = "Share of hitting arrows the Quiver takes back, added per level.", impact = "Higher values reward higher levels more.")
    double returnSharePerLevel = 0.15;
    @ConfigDoc(value = "Stacks of 64 the Quiver holds before adding the level.", impact = "Higher values let the Quiver hold more arrows.")
    int quiverStacksBase = 1;
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
  }
}
