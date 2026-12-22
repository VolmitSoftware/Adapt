package art.arcane.adapt.content.mutation.pairs.nether;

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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Nether leading Axes, third ability: an axe swing chops an arrow, fireball or wither skull flying at you out of the
 * air. The shot is destroyed, never dropped, and bursts forward as a cone of embers that hits and sears what stands in
 * front of you for more than the shot would have dealt.
 */
public final class SplittingHeat extends PairAbility<SplittingHeat.Config> {
  private static final Id ARROW = Id.minecraft("arrow");
  private static final Id SPECTRAL_ARROW = Id.minecraft("spectral_arrow");
  private static final Id FIREBALL = Id.minecraft("fireball");
  private static final Id SMALL_FIREBALL = Id.minecraft("small_fireball");
  private static final Id WITHER_SKULL = Id.minecraft("wither_skull");
  private static final Id AXE_STRIP = Id.minecraft("item.axe.strip");
  private static final Id BLAZE_SHOOT = Id.minecraft("entity.blaze.shoot");

  public SplittingHeat(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, "x" + Format.f(getConfig().damageMultiplier, 1), 2);
    statLore(v, Format.duration(getConfig().searTicks * 50L, 0), 3);
    statLore(v, Format.duration(cooldownMillis(level), 0), 4);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerAnimationEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || e.animation() != PlayerAnimationEvent.Animation.ARM_SWING
        || !AxesKit.countsAsAxe(player, player.inventory().mainHand())) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !readyToFire(player)) {
      return;
    }
    EntityRef shot = incoming(player, byLevel(getConfig().rangeByLevel, level));
    if (shot != null) {
      fire(player, null, shot.location(), false, new Catch(shot));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Catch caught = context(Catch.class);
    if (caught == null || !caught.shot().isValid()) {
      return Outcome.MISSED;
    }
    EntityRef shot = caught.shot();
    PlayerRef player = use.player();
    double damage = shotDamage(shot) * getConfig().damageMultiplier;
    Loc at = shot.location();
    shot.remove();
    Vec3 facing = AxeCleaveArc.level(player.eyeLocation().direction());
    List<LivingRef> struck = cone(player, facing);
    for (LivingRef target : struck) {
      AbilityDamage.deal(target, target instanceof PlayerRef ? damage * getConfig().playerShare : damage, player);
      NetherBurn.sear(this, target, getConfig().searDps, getConfig().searTicks, player);
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    double range = getConfig().coneRange;
    double halfArc = getConfig().coneDegrees * 0.5D;
    cue(at, new FxCue(NetherDeclarations.Cues.SPLITTING_HEAT, FxArgs.builder()
            .vector("direction", facing)
            .number("range", range)
            .number("arc", getConfig().coneDegrees)
            .integer("hits", struck.size())
            .build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
          ElementLooks.slashRig(this, at, facing, Vec3.UP, 0.9D, 100D, 6, SkillMaterial.AXES_STEEL, FxKind.AESTHETIC, player);
          for (double turn = -halfArc; turn <= halfArc + 1.0E-6D; turn += halfArc / 2D) {
            Vec3 ray = turn(facing, turn);
            fallback.trail(Particles.FLAME, ray.x(), 0D, ray.z(), range, 6);
          }
          fallback.burst(Particles.SMOKE, 6, 0.4D).chord(AXE_STRIP, 0.8F, 0.8F, BLAZE_SHOOT, 0.5F, 1.1F);
        });
    return Outcome.QUIET;
  }

  /** The nearest arrow, fireball or wither skull within {@code range} that someone else shot and that flies at the player. */
  private @Nullable EntityRef incoming(PlayerRef player, double range) {
    Vec3 body = player.location().position().add(0D, player.height() * 0.5D, 0D);
    double cos = Math.cos(Math.toRadians(getConfig().approachDegrees));
    EntityRef best = null;
    double bestDistance = range * range;
    for (EntityRef entity : player.world().entitiesIn(Box.around(body, range, range, range),
        (EntityRef candidate) -> candidate.isValid() && catchable(candidate))) {
      if (entity instanceof ProjectileRef projectile && player.uuid().equals(projectile.shooterId())) {
        continue;
      }
      Vec3 to = body.subtract(entity.location().position());
      double distance = to.lengthSquared();
      Vec3 velocity = entity.velocity();
      if (distance > bestDistance || distance < 1.0E-6D || velocity.lengthSquared() < 1.0E-6D
          || velocity.normalize().dot(to.normalize()) < cos) {
        continue;
      }
      best = entity;
      bestDistance = distance;
    }
    return best;
  }

  private static boolean catchable(EntityRef entity) {
    Id type = entity.type();
    return ARROW.equals(type) || SPECTRAL_ARROW.equals(type) || FIREBALL.equals(type) || SMALL_FIREBALL.equals(type)
        || WITHER_SKULL.equals(type);
  }

  /** What the shot would have dealt on a hit: an arrow's damage at its speed, or the configured damage of its type. */
  double shotDamage(EntityRef shot) {
    Id type = shot.type();
    if (ARROW.equals(type) || SPECTRAL_ARROW.equals(type)) {
      double base = shot instanceof ProjectileRef projectile ? projectile.damage() : Double.NaN;
      double perSpeed = Double.isFinite(base) && base > 0D ? base : getConfig().arrowBaseDamage;
      return Math.ceil(perSpeed * shot.velocity().length());
    }
    Double fixed = Map.of(FIREBALL, getConfig().fireballDamage, SMALL_FIREBALL, getConfig().smallFireballDamage,
        WITHER_SKULL, getConfig().witherSkullDamage).get(type);
    return fixed == null ? 0D : fixed;
  }

  /** The creatures in the ember cone ahead of the player that it may hurt, at most the configured count. */
  private List<LivingRef> cone(PlayerRef player, Vec3 facing) {
    double range = getConfig().coneRange;
    double cos = Math.cos(Math.toRadians(getConfig().coneDegrees * 0.5D));
    Vec3 origin = player.location().position();
    List<LivingRef> struck = new ArrayList<>();
    for (EntityRef entity : player.world().entitiesIn(Box.around(origin, range, range, range),
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.isDead())) {
      if (struck.size() >= getConfig().maxTargets) {
        break;
      }
      LivingRef living = (LivingRef) entity;
      Vec3 to = living.location().position().subtract(origin);
      Vec3 flat = new Vec3(to.x(), 0D, to.z());
      if (living.uuid().equals(player.uuid()) || living.has(EntityTrait.ARMOR_STAND) || to.lengthSquared() > range * range
          || flat.lengthSquared() < 1.0E-6D || flat.normalize().dot(facing) < cos
          || isProtectedFriendly(player, living) || !TargetRules.harmable(this, player, living)) {
        continue;
      }
      struck.add(living);
    }
    return struck;
  }

  private static Vec3 turn(Vec3 facing, double degrees) {
    double radians = Math.toRadians(degrees);
    double cos = Math.cos(radians);
    double sin = Math.sin(radians);
    return new Vec3(facing.x() * cos - facing.z() * sin, 0D, facing.x() * sin + facing.z() * cos);
  }

  private record Catch(EntityRef shot) {
  }

  @ConfigDescription("Swinging an axe at an arrow, fireball or wither skull flying at you chops it into a cone of embers.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How close the shot must be to catch it, in blocks, at levels 1, 2 and 3.", impact = "Higher values catch shots further out.")
    double[] rangeByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Most degrees a shot's flight may point away from you and still count as coming at you.", impact = "Higher values catch glancing shots too.")
    double approachDegrees = 45D;
    @ConfigDoc(value = "Length of the ember cone, in blocks.", impact = "Higher values reach further.")
    double coneRange = 6D;
    @ConfigDoc(value = "Full width of the ember cone, in degrees.", impact = "Higher values catch more to the sides.")
    double coneDegrees = 90D;
    @ConfigDoc(value = "Most creatures one cone hits.", impact = "Higher values hit bigger crowds and cost more server time.")
    int maxTargets = 12;
    @ConfigDoc(value = "Cone damage as a multiple of what the shot would have dealt.", impact = "Higher values hit harder.")
    double damageMultiplier = 1.5D;
    @ConfigDoc(value = "Share of the cone damage a player takes.", impact = "Higher values make the cone stronger in PvP.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Sear damage per second on creatures the cone hits.", impact = "Higher values burn harder.")
    double searDps = 1.5D;
    @ConfigDoc(value = "How long the cone sears what it hits, in ticks.", impact = "Higher values burn longer.")
    int searTicks = 60;
    @ConfigDoc(value = "Arrow damage per block per tick of speed when the arrow reports none, as vanilla's base of 2.", impact = "Higher values make caught arrows hit back harder.")
    double arrowBaseDamage = 2D;
    @ConfigDoc(value = "What a caught ghast fireball counts as having dealt.", impact = "Higher values make caught fireballs hit back harder.")
    double fireballDamage = 6D;
    @ConfigDoc(value = "What a caught blaze fireball counts as having dealt.", impact = "Higher values make caught blaze shots hit back harder.")
    double smallFireballDamage = 5D;
    @ConfigDoc(value = "What a caught wither skull counts as having dealt.", impact = "Higher values make caught skulls hit back harder.")
    double witherSkullDamage = 8D;

    public Config() {
      cooldownMillisByLevel = new long[]{8000L, 6000L, 4000L};
    }
  }
}
