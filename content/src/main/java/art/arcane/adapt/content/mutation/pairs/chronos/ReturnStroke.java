package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Chronos leading Axes, first ability: when a Worldsplitter throw starts flying home, the creatures it struck, directly
 * or with its ground smash, are drawn back along the axe's path to just in front of the thrower, slowed.
 */
public final class ReturnStroke extends PairAbility<ReturnStroke.Config> {
  static final Id CUE = Id.adapt("chronos/return_stroke");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WOOD_CHIPS = Id.minecraft("oak_planks");
  private static final Id TRIDENT_RETURN = Sounds.ITEM_TRIDENT_RETURN;

  public ReturnStroke(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
    requires(Worldsplitter.ID);
  }

  /** One returning throw: where it flies home to and the creatures it struck. */
  private record Home(AxeThrow.ReturnStart start, Loc destination) {
  }

  @Override
  protected void onRuntimeActivated() {
    AxeThrow.onReturn(getId(), (PlayerRef player, AxeThrow.ReturnStart start) -> {
      if (!start.struck().isEmpty() && getActiveLevel(player) > 0) {
        fire(player, null, start.from(), false, start);
      }
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maxTargetsByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().slowTicksByLevel, level) * 50L, 1), 2);
  }

  @Override
  public Outcome run(BlockUse use) {
    AxeThrow.ReturnStart start = context(AxeThrow.ReturnStart.class);
    if (start == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    Loc eye = player.eyeLocation();
    Vec3 flat = eye.direction().withY(0D);
    Vec3 ahead = flat.lengthSquared() > 1.0E-6D ? flat.normalize() : Vec3.ZERO;
    Loc destination = player.location().add(ahead.multiply(getConfig().frontDistance));
    Home home = new Home(start, destination);
    int cap = byLevel(getConfig().maxTargetsByLevel, level);
    int slow = byLevel(getConfig().slowTicksByLevel, level);
    AtomicInteger taken = new AtomicInteger();
    boolean[] first = {true};
    for (LivingRef target : List.copyOf(start.struck())) {
      boolean lead = first[0];
      first[0] = false;
      AdaptApi.scheduler().runEntity(target, () -> {
        if (taken.get() < cap && pullable(player, target, destination) && taken.incrementAndGet() <= cap) {
          pull(player, target, home, slow, lead);
        }
      });
    }
    return Outcome.QUIET;
  }

  /** A hostile creature or a willing PvP target that is not a boss, not oversized and may be harmed at both ends. */
  private boolean pullable(PlayerRef player, LivingRef target, Loc destination) {
    if (target.isDead() || !target.isValid() || target.uuid().equals(player.uuid())
        || !target.location().sameWorld(player.location())
        || !TargetRules.harmable(this, player, target) || !canPVE(player, destination)) {
      return false;
    }
    if (target instanceof PlayerRef) {
      return true;
    }
    return target.has(EntityTrait.ENEMY) && !TargetRules.claimed(target) && !TargetRules.isBoss(target)
        && target.height() <= player.height() * getConfig().maxSizeRatio;
  }

  private void pull(PlayerRef player, LivingRef target, Home home, int slowTicks, boolean lead) {
    Loc from = target.location();
    Vec3 goal = home.destination().position();
    if (target instanceof PlayerRef) {
      goal = from.position().add(goal.subtract(from.position()).multiply(getConfig().playerPullShare));
    } else {
      target.addEffect(EffectInstance.of(SLOWNESS, slowTicks, getConfig().slowAmplifier));
    }
    draw(player, from, home, target, lead);
    step(target, goal, getConfig().pullTicks);
  }

  /** Sets the velocity that closes the remaining distance by the last tick, capped; no teleport. */
  private void step(LivingRef target, Vec3 goal, int ticksLeft) {
    if (ticksLeft <= 0 || target.isDead() || !target.isValid()) {
      return;
    }
    Vec3 now = target.location().position();
    Vec3 flat = goal.subtract(now).withY(0D);
    if (flat.length() < getConfig().arrivedDistance) {
      return;
    }
    Vec3 along = flat.multiply(1D / ticksLeft);
    double speed = along.length();
    if (speed > getConfig().maxPullSpeed) {
      along = along.multiply(getConfig().maxPullSpeed / speed);
    }
    double lift = Math.max(-getConfig().maxLift, Math.min(getConfig().maxLift, (goal.y() - now.y()) / ticksLeft));
    target.setVelocity(new Vec3(along.x(), Math.max(lift, target.velocity().y()), along.z()));
    AdaptApi.scheduler().runEntity(target, () -> step(target, goal, ticksLeft - 1), 1L);
  }

  /** The axe's flight run backward from the victim to the thrower, in sepia, with chips and amethyst dust. */
  private void draw(PlayerRef player, Loc from, Home home, LivingRef target, boolean lead) {
    Loc body = from.add(0D, target.height() * 0.5D, 0D);
    FxArgs path = FxArgs.builder().number("dx", home.destination().x() - body.x())
        .number("dy", home.destination().y() + 1D - body.y()).number("dz", home.destination().z() - body.z())
        .flag("lead", lead).integer("ticks", getConfig().pullTicks).build();
    cue(body, new FxCue(CUE, path), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> {
      cueFx.particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(WOOD_CHIPS)), 6, 0.3D, 0.4D,
          0.3D, 0.05D, 0D);
      cueFx.particle(Particles.dust(SkillMaterial.CHRONOS_AMETHYST, 0.8F), 6, 0.3D, 0.4D, 0.3D, 0.1D, 0D);
      if (lead) {
        cueFx.sound(TRIDENT_RETURN, 0.6F, 0.8F);
        cueFx.sound(Sounds.BLOCK_WOOD_BREAK, 0.5F, 0.6F);
      }
    });
    ChronosCues.packCard(this, body, player, PackLook.TIME_HAND, SkillMaterial.CHRONOS_BRASS, 0.6D, Quat.IDENTITY,
        getConfig().pullTicks);
  }

  @Override
  public void unregister() {
    AxeThrow.onReturn(getId(), null);
    super.unregister();
  }

  @ConfigDescription("A Worldsplitter throw flying home drags the creatures it struck back to your feet, slowed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most creatures one throw pulls at levels 1, 2 and 3.", impact = "Higher values gather bigger crowds.")
    int[] maxTargetsByLevel = {3, 5, 8};
    @ConfigDoc(value = "Ticks of Slowness a pulled creature gets at levels 1, 2 and 3.", impact = "Higher values leave the crowd slow longer.")
    int[] slowTicksByLevel = {30, 40, 50};
    @ConfigDoc(value = "Slowness amplifier a pulled creature gets; 2 is Slowness III.", impact = "Higher values slow the crowd more.")
    int slowAmplifier = 2;
    @ConfigDoc(value = "Share of the distance a pulled player travels; players are never slowed.", impact = "Higher values pull players closer.")
    double playerPullShare = 0.5D;
    @ConfigDoc(value = "Largest creature height, as a multiple of yours, that can be pulled.", impact = "Higher values let bigger mobs be dragged.")
    double maxSizeRatio = 2D;
    @ConfigDoc(value = "Blocks in front of you the pulled creatures are drawn to.", impact = "Higher values stop the crowd farther away.")
    double frontDistance = 2D;
    @ConfigDoc(value = "Ticks the pull lasts.", impact = "Higher values draw the crowd in more slowly.")
    int pullTicks = 10;
    @ConfigDoc(value = "Fastest pull, in blocks per tick.", impact = "Higher values drag distant creatures faster.")
    double maxPullSpeed = 1.6D;
    @ConfigDoc(value = "Most upward push per tick that climbs a creature to your level.", impact = "Higher values lift creatures over small steps.")
    double maxLift = 0.4D;
    @ConfigDoc(value = "Horizontal distance, in blocks, at which a creature counts as arrived.", impact = "Higher values stop the pull sooner.")
    double arrivedDistance = 0.4D;

    public Config() {
      cooldownMillisByLevel = new long[]{0L, 0L, 0L};
    }
  }
}
