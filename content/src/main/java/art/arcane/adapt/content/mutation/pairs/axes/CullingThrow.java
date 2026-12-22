package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Axes leading Hunter, second ability: a Worldsplitter throw that hits a badly wounded mob kills it outright, then leaps
 * on to the nearest other wounded hostile, culling each one that qualifies. Bosses, wardens, elder guardians, raid
 * captains, named and claimed creatures and anything over the max health cap are never culled; players are never
 * executed and only take a bonus below the player threshold.
 */
public final class CullingThrow extends PairAbility<CullingThrow.Config> {
  /** Ticks between one leap leaving and its strike landing. */
  static final int CHAIN_TICKS = 2;
  private static final Id MAGIC = Id.minecraft("magic");
  private static final Id HOWL = Id.minecraft("entity.wolf.howl");
  private static final ParticleSpec BLOOD = Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.6F);

  public CullingThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
    requires(Worldsplitter.ID);
    AxesKit.onImpact(Id.adapt("axes/pair/culling_throw"), this::impact);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().thresholdByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().chainsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null && !e.isCancelled()) {
      impact(impact);
    }
  }

  private void impact(AxesKit.Impact impact) {
    PlayerRef player = impact.thrower();
    if (impact.hitEntity() instanceof LivingRef target && !target.isDead() && getActiveLevel(player) > 0
        && canDamageTarget(player, target)) {
      fire(player, target, target.location(), false, new Throw(impact.axeType()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Throw thrown = context(Throw.class);
    if (thrown == null || !(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    double damage = AxeThrow.meleeBaseDamage(thrown.axe());
    if (target instanceof PlayerRef) {
      if (share(target) > getConfig().playerThreshold) {
        return Outcome.MISSED;
      }
      AbilityDamage.deal(target, damage * getConfig().playerBonus, player);
      return Outcome.QUIET;
    }
    if (!cullable(target, level)) {
      return Outcome.MISSED;
    }
    cull(player, target);
    Set<UUID> struck = new HashSet<>();
    struck.add(target.uuid());
    Loc from = target.location().add(0D, target.height() * 0.5D, 0D);
    int chains = byLevel(getConfig().chainsByLevel, level);
    for (int leap = 0; leap < chains; leap++) {
      LivingRef next = nextPrey(player, from, struck);
      if (next == null) {
        break;
      }
      struck.add(next.uuid());
      Loc to = next.location().add(0D, next.height() * 0.5D, 0D);
      streak(player, from, to);
      int lands = (leap + 1) * CHAIN_TICKS;
      AdaptApi.scheduler().runEntity(next, () -> strike(player, next, level, damage), lands);
      from = to;
    }
    addStat(player, "axes.culling-throw.culls", 1);
    return Outcome.QUIET;
  }

  /** Culls {@code target} when it still qualifies as the leap arrives, else hits it for the throw's damage. */
  private void strike(PlayerRef player, LivingRef target, int level, double damage) {
    if (target.isDead() || !target.isValid() || !canDamageTarget(player, target)) {
      return;
    }
    if (cullable(target, level)) {
      cull(player, target);
    } else {
      AbilityDamage.deal(target, damage, player);
    }
  }

  /** Magic damage of the remaining health times the margin, credited to the player, so armor cannot save it. */
  private void cull(PlayerRef player, LivingRef target) {
    AbilityDamage.dealAs(target, target.health() * getConfig().cullMargin, MAGIC, player);
    collapse(player, target);
  }

  /** At or under the level's health share, at most the level's max health, and not a boss or a claimed creature. */
  boolean cullable(LivingRef target, int level) {
    return !(target instanceof PlayerRef) && share(target) <= byLevel(getConfig().thresholdByLevel, level)
        && !TargetRules.isBoss(target, byLevel(getConfig().maxHealthByLevel, level)) && !TargetRules.claimed(target);
  }

  /** The nearest unstruck hostile at or under the chain health share within the chain range of {@code from}. */
  private LivingRef nextPrey(PlayerRef player, Loc from, Set<UUID> struck) {
    double range = getConfig().chainRange;
    return AxesKit.around(player, from, range).stream()
        .filter((LivingRef candidate) -> !struck.contains(candidate.uuid()) && !candidate.isDead()
            && !(candidate instanceof PlayerRef) && hostile(player, candidate) && !TargetRules.claimed(candidate)
            && !candidate.has(EntityTrait.VILLAGER) && !candidate.has(EntityTrait.GOLEM)
            && share(candidate) <= getConfig().chainHealthShare && canDamageTarget(player, candidate))
        .min(Comparator.comparingDouble((LivingRef candidate) -> candidate.location().distanceSquared(from)))
        .orElse(null);
  }

  private static boolean hostile(PlayerRef player, LivingRef candidate) {
    if (candidate.has(EntityTrait.ENEMY)) {
      return true;
    }
    return candidate instanceof MobRef mob && mob.target() != null && player.uuid().equals(mob.target().uuid());
  }

  private static double share(LivingRef target) {
    return target.maxHealth() <= 0D ? 1D : target.health() / target.maxHealth();
  }

  /** A red streak from {@code from} to {@code to} as the axe leaps on. */
  private void streak(PlayerRef player, Loc from, Loc to) {
    Vec3 offset = to.position().subtract(from.position());
    cue(from, new FxCue(AxesDeclarations.CUE_CULLING_THROW, FxArgs.builder().flag("leap", true)
            .number("x", offset.x()).number("y", offset.y()).number("z", offset.z()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter plain) -> plain
            .line(BLOOD, offset.x(), offset.y(), offset.z(), 8)
            .sound(HOWL, 0.25F, 1.2F));
  }

  /** A short crack at the culled creature as it collapses. */
  private void collapse(PlayerRef player, LivingRef target) {
    Loc at = target.location().add(0D, target.height() * 0.5D, 0D);
    cue(at, new FxCue(AxesDeclarations.CUE_CULLING_THROW, FxArgs.builder().number("height", target.height()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter plain) -> plain
            .particle(BLOOD, 8, 0D, 0D, 0D, 0.3D, 0D)
            .particle(Particles.CRIT, 6, 0D, 0D, 0D, 0.3D, 0.1D)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.9F, 0.7F));
  }

  /** The axe a throw carried. */
  private record Throw(Id axe) {
  }

  @ConfigDescription("A thrown axe kills a badly wounded mob outright and leaps on to the next wounded hostile.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health share at or under which a struck mob is culled at levels 1, 2 and 3.", impact = "Higher values cull healthier mobs.")
    double[] thresholdByLevel = {0.25D, 0.3D, 0.35D};
    @ConfigDoc(value = "Most max health a culled mob may have at levels 1, 2 and 3.", impact = "Higher values cull bigger mobs.")
    double[] maxHealthByLevel = {60D, 80D, 100D};
    @ConfigDoc(value = "Leaps to further wounded hostiles after a cull at levels 1, 2 and 3.", impact = "Higher values chain further.")
    int[] chainsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks a leap reaches for the next wounded hostile.", impact = "Higher values chain to farther mobs.")
    double chainRange = 8D;
    @ConfigDoc(value = "Health share at or under which a hostile can be leapt to.", impact = "Higher values chain to healthier mobs.")
    double chainHealthShare = 0.5D;
    @ConfigDoc(value = "Health share at or under which a struck player takes the bonus.", impact = "Higher values give the bonus sooner.")
    double playerThreshold = 0.3D;
    @ConfigDoc(value = "Extra throw damage a wounded player takes, as a share of the axe's damage.", impact = "Higher values hurt wounded players more.")
    double playerBonus = 0.4D;
    @ConfigDoc(value = "Cull damage as a multiple of the remaining health, so resistance cannot leave it standing.", impact = "Lower values let resistant mobs survive a cull.")
    double cullMargin = 2D;
  }
}
