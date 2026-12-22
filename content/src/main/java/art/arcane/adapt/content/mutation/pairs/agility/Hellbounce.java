package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.ProjectileReturn;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.Environment;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Agility leading Nether, first ability: a fireball, wither skull or burning arrow that Untouchable sidesteps flies back
 * at whoever threw it, hotter against mobs, and sets it burning for Brimstone's time. In the Nether the sidestep also
 * works while you walk. Bosses are dodged but never answered; players are answered at their own damage while you
 * sprint.
 */
public final class Hellbounce extends PairAbility<Hellbounce.Config> {
  private static final Id CUE = Id.adapt("agility/hellbounce");
  private static final Set<Id> FIRE_SHOTS = Set.of(Id.minecraft("fireball"), Id.minecraft("small_fireball"),
      Id.minecraft("wither_skull"), Id.minecraft("dragon_fireball"));
  private static final int PRUNE_AT = 128;
  private final Map<UUID, Long> returned = new ConcurrentHashMap<>();

  public Hellbounce(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
    requires(Untouchable.ID);
    Untouchable.extraDodge(getId(), this::walkingChance);
    Untouchable.onSidestep(this::sidestepped);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageMultiplierByLevel, level), 1) + "x", 1);
    statLore(v, Format.f(getConfig().playerMultiplier, 1) + "x", 2);
  }

  /** A fireball, small fireball, wither skull, dragon fireball or anything shot while burning. */
  static boolean fiery(ProjectileRef shot) {
    return FIRE_SHOTS.contains(shot.type()) || shot.fireTicks() > 0;
  }

  /** Untouchable's own chance for a walking or standing target in the Nether, against a fire shot from a creature. */
  private Double walkingChance(PlayerRef player, ProjectileRef shot) {
    if (!isRuntimeRegistered() || getActiveLevel(player) <= 0 || !fiery(shot) || shot.shooter() instanceof PlayerRef
        || player.world().environment() != Environment.NETHER) {
      return 0D;
    }
    Untouchable guard = AgilityMoves.untouchable();
    int guardLevel = AgilityMoves.level(guard, player);
    return guardLevel <= 0 ? 0D : guard.getDodgeChance(guardLevel);
  }

  private void sidestepped(PlayerRef player, ProjectileRef shot) {
    if (isRuntimeRegistered() && fiery(shot) && getActiveLevel(player) > 0) {
      fire(player, shot.shooter(), player.location(), false, shot);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ProjectileRef shot = context(ProjectileRef.class);
    if (shot == null || !(shot.shooter() instanceof LivingRef shooter) || shooter.isDead() || TargetRules.isBoss(shooter)
        || getActiveDamageLevel(player, shooter) <= 0) {
      return Outcome.MISSED;
    }
    double factor;
    if (shooter instanceof PlayerRef) {
      if (!player.isSprinting()) {
        return Outcome.MISSED;
      }
      factor = getConfig().playerMultiplier;
    } else {
      factor = byLevel(getConfig().damageMultiplierByLevel, use.level());
    }
    double power = shot.acceleration().length();
    if (!ProjectileReturn.reverse(this, shot, player, shooter, factor)) {
      return Outcome.MISSED;
    }
    if (power > 0D && shot.velocity().lengthSquared() > 1.0E-9D) {
      // Fireballs steer by their acceleration; turn it with the shot or it curves back.
      shot.setAcceleration(shot.velocity().normalize().multiply(power));
    }
    long now = AgilityMoves.now();
    returned.put(shot.uuid(), now + getConfig().returnTicks);
    if (returned.size() > PRUNE_AT) {
      returned.values().removeIf((Long until) -> until < now);
    }
    addStat(player, "agility.hellbounce.returns", 1);
    Vec3 to = shooter.location().position().add(0D, shooter.height() * 0.6D, 0D)
        .subtract(player.location().position());
    cue(player.location(), new FxCue(CUE, AgilityMoves.args(this).vector("to", to)
        .color("ember", SkillMaterial.NETHER_EMBER).color("air", SkillMaterial.AGILITY_AIR).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .burst(Particles.FLAME, getConfig().plainFlames, 0.35D)
            .sound(Id.minecraft("entity.ghast.shoot"), 0.9F, 0.6F));
    return Outcome.QUIET;
  }

  /** A returned shot that lands sets its target burning for Brimstone's time. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (returned.isEmpty() || e.isCancelled() || !(e.damager() instanceof ProjectileRef shot)
        || returned.remove(shot.uuid()) == null || !(shot.shooter() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target) || !TargetRules.harmable(this, player, target)) {
      return;
    }
    AgilityNetherFire.ignite(player, target);
  }

  @ConfigDescription("Fire shots you sidestep fly back at their shooter, hotter, and in the Nether you sidestep them walking.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage a returned shot deals to a mob, as a multiple of its own, at levels 1, 2 and 3.", impact = "Higher values kill ghasts and blazes faster.")
    double[] damageMultiplierByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Damage a returned shot deals to a player, as a multiple of its own.", impact = "Higher values punish fire arrows harder.")
    double playerMultiplier = 1D;
    @ConfigDoc(value = "Ticks a returned shot can still set its target burning.", impact = "Higher values cover longer flights.")
    long returnTicks = 200L;
    @ConfigDoc(value = "Flame specks in the sidestep burst on plain clients.", impact = "Higher values draw a thicker burst.")
    int plainFlames = 6;
  }
}
