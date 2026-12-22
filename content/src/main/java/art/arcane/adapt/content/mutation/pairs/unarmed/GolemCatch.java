package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedHolds;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.SeismicThrow;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Golemancy, first ability: a creature you throw with Seismic Throw curves to your nearest combat golem,
 * which catches it, holds it a moment and slams it down. The slam sets off Seismic Throw's landing wave at the golem and
 * feeds your combo.
 */
public final class GolemCatch extends HurlAbility<GolemCatch.Config> {
  private static final Set<GolemBody> COMBAT = fighters();
  private final Set<UUID> steering = ConcurrentHashMap.newKeySet();

  public GolemCatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_bars"));
    needs(PlatformNeed.attribute(Attributes.ATTACK_DAMAGE));
  }

  private static Set<GolemBody> fighters() {
    Set<GolemBody> bodies = EnumSet.noneOf(GolemBody.class);
    for (GolemBody body : GolemBody.values()) {
      if (body.fights()) {
        bodies.add(body);
      }
    }
    return bodies;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().slamByLevel, level), 0), 2);
  }

  @Override
  protected void thrown(PlayerRef player, LivingRef target) {
    if (target instanceof PlayerRef || steering.contains(target.uuid())) {
      return;
    }
    List<GolemHandle> golems = UnarmedGolems.near(player.uuid(), player.location(),
        byLevel(getConfig().rangeByLevel, getActiveLevel(player)), COMBAT);
    if (golems.isEmpty()) {
      return;
    }
    GolemHandle nearest = golems.stream()
        .min(Comparator.comparingDouble((GolemHandle golem) -> golem.entity().location().distanceSquared(player.location())))
        .orElseThrow();
    fire(player, target, target.location(), false, nearest);
  }

  @Override
  public void unregister() {
    steering.clear();
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    LivingRef target = use.target();
    PlayerRef player = use.player();
    if (golem == null || target == null || target instanceof PlayerRef || !canDamageTarget(player, target)) {
      return Outcome.MISSED;
    }
    MobRef body = golem.entity();
    double factor = byLevel(getConfig().slamByLevel, use.level());
    steering.add(target.uuid());
    Fx.cue(this, target, new FxCue(UnarmedDeclarations.cue("golem_catch"),
            FxArgs.builder().integer("ticks", getConfig().maxFlightTicks).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.CLOUD, 4, 0.2D, 0.2D, 0.2D, 0.02D, 0D));
    Flight.home(target, () -> golemPoint(body), getConfig().steer, getConfig().maxFlightTicks, (Flight flight) -> {
      if (!body.isValid() || body.isDead()) {
        steering.remove(target.uuid());
        return true;
      }
      if (reached(target.location(), body.location())) {
        steering.remove(target.uuid());
        grab(player, target, body, factor);
        return true;
      }
      boolean over = flight.landed() || flight.wall() != null || flight.ticks() >= getConfig().maxFlightTicks;
      if (over) {
        steering.remove(target.uuid());
      }
      return over;
    });
    return Outcome.lasting(target, getConfig().maxFlightTicks);
  }

  private @Nullable Loc golemPoint(MobRef body) {
    return body.isValid() && !body.isDead() ? body.location() : null;
  }

  private boolean reached(Loc creature, Loc golem) {
    if (!creature.sameWorld(golem)) {
      return false;
    }
    double dx = creature.x() - golem.x();
    double dz = creature.z() - golem.z();
    return (dx * dx) + (dz * dz) <= getConfig().catchRadius * getConfig().catchRadius
        && Math.abs(creature.y() - golem.y()) <= getConfig().catchReach;
  }

  private void grab(PlayerRef player, LivingRef target, MobRef body, double factor) {
    int hold = getConfig().holdTicks;
    if (!UnarmedHolds.hold(body, player, target, hold)) {
      slam(player, target, body, factor);
      return;
    }
    body.swingHand(Hand.OFF_HAND);
    AdaptApi.scheduler().runEntity(target, () -> slam(player, target, body, factor), hold);
  }

  private void slam(PlayerRef player, LivingRef target, MobRef body, double factor) {
    if (!target.isValid() || target.isDead() || !canDamageTarget(player, target)) {
      return;
    }
    double attack = body.hasAttribute(Attributes.ATTACK_DAMAGE) ? body.attributeValue(Attributes.ATTACK_DAMAGE)
        : getConfig().fallbackAttack;
    AbilityDamage.deal(target, attack * factor, player);
    body.swingHand(Hand.MAIN_HAND);
    SeismicThrow wave = UnarmedKit.grapple(player);
    Loc at = body.isValid() ? body.location() : target.location();
    if (wave != null) {
      wave.shockwave(player, at, getConfig().waveScale, Set.<UUID>of(target.uuid(), body.uuid()));
    }
    UnbrokenCombo combo = UnarmedKit.combo(player);
    if (combo != null) {
      combo.addStacks(player, getConfig().stacks);
    }
    Fx.cue(this, target.location().add(0D, 0.1D, 0D), new FxCue(UnarmedDeclarations.cue("golem_catch_slam"),
            FxArgs.builder().vector("golem", at.position().add(0D, body.height() * 0.8D, 0D)).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.EXPLOSION, 1, 0D, 0D, 0D, 0D, 0D)
            .sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.9F, 0.9F));
  }

  @ConfigDescription("A creature you throw curves to your nearest combat golem, which catches and slams it, setting off Seismic Throw's wave.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around you a combat golem must be within to catch a throw, at levels 1, 2 and 3.", impact = "Higher values catch throws from farther golems.")
    double[] rangeByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Share of the golem's attack the slam deals at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] slamByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Most radians per tick the flight bends toward the golem.", impact = "Higher values curve harder and reach the golem sooner.")
    double steer = 0.35D;
    @ConfigDoc(value = "Blocks across from the golem the creature must come to be caught.", impact = "Higher values catch wider.")
    double catchRadius = 1.5D;
    @ConfigDoc(value = "Blocks above or below the golem the creature may pass and still be caught.", impact = "Higher values catch higher and lower flights.")
    double catchReach = 3D;
    @ConfigDoc(value = "Ticks the golem holds the caught creature before the slam.", impact = "Higher values hold it longer.")
    int holdTicks = 12;
    @ConfigDoc(value = "Combo stacks the slam adds to you.", impact = "Higher values feed your combo faster.")
    int stacks = 2;
    @ConfigDoc(value = "Size of Seismic Throw's landing wave at the golem, as a share of its normal radius and damage.", impact = "Higher values make the wave bigger and harder.")
    double waveScale = 1D;
    @ConfigDoc(value = "Longest a throw is steered, in ticks.", impact = "Higher values catch longer throws.")
    int maxFlightTicks = 40;
    @ConfigDoc(value = "Attack used when the golem's attack cannot be read.", impact = "Match it to an iron golem's attack.")
    double fallbackAttack = 15D;
  }
}
