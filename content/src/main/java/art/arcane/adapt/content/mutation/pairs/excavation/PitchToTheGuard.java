package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.Slams;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Excavation leading Golemancy, second ability: every slam, Landshaper's or the Earth Mover wave, throws the mobs it hits
 * toward your nearest Guardian golem, which strikes each one as it lands. Your golems in range also run faster for a
 * few seconds, so the catch is where the mobs come down.
 */
public final class PitchToTheGuard extends PairAbility<PitchToTheGuard.Config> {
  private static final String ROUTE = "excavation/pitch_to_the_guard";
  private static final Id SPEED_KEY = Id.adapt("excavation/pitch_to_the_guard");
  private final Map<UUID, Long> hurrying = new ConcurrentHashMap<>();

  public PitchToTheGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    Slams.route(ROUTE, this::slammed);
  }

  @Override
  public void unregister() {
    hurrying.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, "x" + Format.f(byLevel(getConfig().strikeByLevel, level), 2), 2);
  }

  private void slammed(Slams.Slam slam) {
    if (getActiveLevel(slam.owner()) > 0) {
      fire(slam.owner(), null, slam.origin(), false, slam);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Slams.Slam slam = context(Slams.Slam.class);
    if (slam == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    double range = byLevel(getConfig().rangeByLevel, use.level());
    GolemHandle guardian = OwnedGolems.nearest(owner, owner.location(), range,
        (GolemHandle handle) -> handle.state().cores().contains(GolemCoreType.GUARDIAN));
    if (guardian == null) {
      return Outcome.MISSED;
    }
    MobRef golem = guardian.entity();
    double multiplier = byLevel(getConfig().strikeByLevel, use.level());
    int pitched = 0;
    for (LivingRef target : new ArrayList<>(slam.hit())) {
      if (pitch(owner, golem, target, multiplier)) {
        pitched++;
      }
    }
    if (pitched == 0) {
      return Outcome.MISSED;
    }
    hurry(owner, range);
    return Outcome.INSTANT;
  }

  private boolean pitch(PlayerRef owner, MobRef golem, LivingRef target, double multiplier) {
    if (target instanceof PlayerRef || !target.isValid() || target.isDead() || !TargetRules.movable(owner, target)
        || !TargetRules.harmable(this, owner, target)) {
      return false;
    }
    Vec3 toward = golem.location().position().subtract(target.location().position()).withY(0D);
    ExcavationFidelity.cue(this, target, "pitch_to_the_guard", FxArgs.builder().vector("to", golem.location().position())
            .integer("ticks", getConfig().strikeTicks).build(), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> fx.particle(Particles.POOF, 4, 0, 0.3D, 0, 0.2D, 0.02D).sound(Sounds.BLOCK_GRAVEL_BREAK, 0.6F, 0.8F));
    AdaptApi.scheduler().runEntity(target, () -> {
      if (toward.lengthSquared() > 0.01D) {
        double speed = Math.min(getConfig().maxThrowSpeed, Math.sqrt(toward.length()) * getConfig().speedPerRoot);
        target.setVelocity(toward.normalize().multiply(speed).withY(getConfig().lift));
      }
    }, 1L);
    if (ExcavationFidelity.landings()) {
      strikeOnLanding(owner, golem, target, multiplier);
    } else {
      AdaptApi.scheduler().runEntity(target, () -> strike(owner, golem, target, multiplier), getConfig().strikeTicks);
    }
    return true;
  }

  private void strike(PlayerRef owner, MobRef golem, LivingRef target, double multiplier) {
    if (!target.isValid() || target.isDead() || !golem.isValid()
        || target.location().distance(golem.location()) > getConfig().strikeReach) {
      return;
    }
    double attack = golem.hasAttribute(Attributes.ATTACK_DAMAGE) ? golem.attributeValue(Attributes.ATTACK_DAMAGE) : getConfig().fallbackAttack;
    golem.setTarget(target);
    golem.swingHand(Hand.MAIN_HAND);
    AbilityDamage.dealAs(target, attack * multiplier, Id.minecraft("player_attack"), owner);
    ExcavationFidelity.cue(this, target, "pitch_to_the_guard", FxArgs.builder().flag("strike", true).build(), FxPriority.COMBAT,
        FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx.particle(Particles.POOF, 6, 0, 0.5D, 0, 0.3D, 0.03D)
            .sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.8F, 1.0F));
  }

  /** Watches the thrown mob each tick and swings the golem on the tick it touches down. */
  private void strikeOnLanding(PlayerRef owner, MobRef golem, LivingRef target, double multiplier) {
    AtomicBoolean airborne = new AtomicBoolean(false);
    AtomicInteger ticks = new AtomicInteger();
    AtomicReference<TaskHandle> task = new AtomicReference<>();
    task.set(AdaptApi.scheduler().repeatEntity(target, () -> {
      int age = ticks.incrementAndGet();
      boolean grounded = target.isOnGround();
      if (!grounded) {
        airborne.set(true);
      }
      boolean landed = airborne.get() && grounded;
      if (!landed && age < getConfig().strikeTicks * 3 && target.isValid() && !target.isDead()) {
        return;
      }
      TaskHandle handle = task.get();
      if (handle != null) {
        handle.cancel();
      }
      if (landed) {
        strike(owner, golem, target, multiplier);
      }
    }, 2L, 1L, () -> {
    }));
  }

  /** Your golems within {@code range} gain the speed boost for a few seconds. */
  private void hurry(PlayerRef owner, double range) {
    long until = AdaptApi.clock().millis() + getConfig().hurryTicks * 50L;
    for (GolemHandle handle : OwnedGolems.within(owner, owner.location(), range, (GolemHandle any) -> true)) {
      MobRef body = handle.entity();
      body.setTransientModifier(Attributes.MOVEMENT_SPEED,
          new AttributeMod(SPEED_KEY, getConfig().hurryBonus, AttributeOperation.ADD_MULTIPLIED_TOTAL));
      hurrying.put(body.uuid(), until);
      AdaptApi.scheduler().runEntity(body, () -> relax(body, until), getConfig().hurryTicks, () -> hurrying.remove(body.uuid(), until));
    }
  }

  private void relax(MobRef body, long until) {
    if (hurrying.remove(body.uuid(), until)) {
      body.removeModifier(Attributes.MOVEMENT_SPEED, SPEED_KEY);
    }
  }

  @ConfigDescription("Slams throw the mobs they hit to your Guardian golem, which strikes each on landing, and speed up your golems.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks to your Guardian golem it must be within at levels 1, 2 and 3.", impact = "Higher values pitch to golems farther away and speed up more golems.")
    double[] rangeByLevel = {12D, 16D, 24D};
    @ConfigDoc(value = "Golem strike as a multiple of its attack at levels 1, 2 and 3.", impact = "Higher values make the catch hit harder.")
    double[] strikeByLevel = {1.5D, 1.75D, 2D};
    @ConfigDoc(value = "Fastest throw toward the golem.", impact = "Higher values carry mobs farther.")
    double maxThrowSpeed = 1.2D;
    @ConfigDoc(value = "Throw speed per square root of the distance to the golem.", impact = "Higher values throw harder over the same distance.")
    double speedPerRoot = 0.25D;
    @ConfigDoc(value = "Upward speed of the throw.", impact = "Higher values loft mobs higher.")
    double lift = 0.4D;
    @ConfigDoc(value = "Ticks after the throw the golem strikes when landings cannot be read, about when the mob lands.", impact = "Raise it for longer throws.")
    int strikeTicks = 20;
    @ConfigDoc(value = "Blocks from the golem a landed mob must be for the strike.", impact = "Higher values forgive short throws.")
    double strikeReach = 4D;
    @ConfigDoc(value = "Attack damage used for a golem that reports none.", impact = "Higher values make such a golem strike harder.")
    double fallbackAttack = 7D;
    @ConfigDoc(value = "Extra movement speed your golems in range gain, as a share of their speed.", impact = "Higher values make golems faster after a slam.")
    double hurryBonus = 0.25D;
    @ConfigDoc(value = "Ticks the speed boost lasts.", impact = "Higher values keep your golems hurried longer.")
    int hurryTicks = 100;
  }
}
