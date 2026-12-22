package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilityWallLatch;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Golemancy leading Agility, first ability: Living Ledge throws you off your golem and lets you latch onto it. */
class LivingLedgeTest extends GolemAbilityTest {
  private static final Vec3 LOOK = new Vec3(0D, 0D, 1D);

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillAgility.class;
  }

  @Override
  String partner() {
    return "agility";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  private Skyrunner sky;

  /** The ability at {@code level} with Skyrunner, which holds Super Jump, Wall Jump and Air Dash on a mutated line. */
  private LivingLedge ready(int level) {
    learn(level);
    sky = bench.upgrade("agility", Skyrunner.class, 1);
    return handler(LivingLedge.class);
  }

  /** How many Skyrunner charges the airborne player could still be given back before the pool is full. */
  private int missingCharges() {
    int missing = 0;
    while (sky.refundCharge(bench.player)) {
      missing++;
    }
    return missing;
  }

  private void chargedJump() {
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerJumpEvent(bench.player, bench.player.location()));
    bench.advance(6);
  }

  @Test
  void aChargedJumpBesideAnIronGolemThrowsThePlayerByTheLevelsReach() {
    LivingLedge ledge = ready(1);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 1.5D, 0.5D);
    List<AdaptEffectEvent> cues = watchCues();

    chargedJump();

    LivingLedge.Arc arc = LivingLedge.arc(LOOK, 1, ledge.getConfig());
    assertThat(arc.reach()).isCloseTo(12D, within(0.3D));
    assertThat(bench.player.velocity().z()).isCloseTo(arc.launch().z(), within(1.0E-6D));
    assertThat(bench.player.velocity().y()).isCloseTo(arc.launch().y(), within(1.0E-6D));
    assertThat(named(cues, GolemancyDeclarations.CUE_LIVING_LEDGE)).hasSize(1);
  }

  @Test
  void higherLevelsThrowFartherAndUpWithoutPassingTheSpeedCap() {
    LivingLedge ledge = ready(3);
    LivingLedge.Config config = ledge.getConfig();
    double cap = config.windChargePush * config.launchCapShare;

    LivingLedge.Arc far = LivingLedge.arc(LOOK, 3, config);
    LivingLedge.Arc up = LivingLedge.arc(new Vec3(0D, 0.95D, 0.3D), 3, config);

    assertThat(far.reach()).isCloseTo(22D, within(1.2D)).isGreaterThan(LivingLedge.arc(LOOK, 2, config).reach());
    assertThat(far.carryTicks()).isPositive();
    assertThat(far.launch().length()).isLessThanOrEqualTo(cap + 1.0E-9D);
    assertThat(far.launch().withY(0D).add(far.carry()).length()).isLessThanOrEqualTo(cap);
    assertThat(up.launch().x()).isZero();
    assertThat(up.apex()).isCloseTo(14D, within(0.2D));
    assertThat(LivingLedge.arc(new Vec3(0D, 0.95D, 0.3D), 1, config).apex()).isCloseTo(8D, within(0.2D));
  }

  @Test
  void anUnchargedJumpOrAFrostGolemThrowsNothing() {
    ready(3);
    rig.golem(GolemBody.FROST, GolemCoreType.GUARDIAN, 1.5D, 0.5D);
    chargedJump();
    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);

    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, -0.5D, 0.5D);
    bench.player.setSneaking(false);
    bench.adapt.post(new PlayerJumpEvent(bench.player, bench.player.location()));
    bench.advance(6);
    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void withoutSkyrunnerAChargedJumpThrowsNothing() {
    learn(3);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 1.5D, 0.5D);

    chargedJump();

    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void theThrowGivesBackOneAirDashChargeOnlyWhenOneWasSpent() {
    ready(1);
    PairCooldowns.set(handler(LivingLedge.class), 0L);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 1.5D, 0.5D);
    rig.golem(GolemBody.COPPER, GolemCoreType.GUARDIAN, -0.5D, 0.5D);
    sky = bench.upgrade("agility", Skyrunner.class, 3);
    int full = sky.getMidAirCharges(3);
    bench.player.setOnGround(false);
    sky.setCharges(bench.player, full - 2, full);

    chargedJump();

    assertThat(missingCharges()).as("one of the two spent charges came back").isEqualTo(1);

    chargedJump();
    assertThat(missingCharges()).as("a full pool stays full").isZero();
  }

  @Test
  void theLandingIsFreeUpToTheApexPlusFourAndHurtsAboveIt() {
    LivingLedge ledge = ready(1);
    PairCooldowns.set(ledge, 0L);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 1.5D, 0.5D);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, -0.5D, 0.5D);
    double apex = LivingLedge.arc(LOOK, 1, ledge.getConfig()).apex();

    chargedJump();
    bench.player.setFallDistance((float) (apex + 3.5D));
    assertThat(fall().isCancelled()).isTrue();
    bench.player.setFallDistance((float) (apex + 3.5D));
    assertThat(fall().isCancelled()).as("the waiver covers one landing").isFalse();

    chargedJump();
    bench.player.setFallDistance((float) (apex + 6D));
    assertThat(fall().isCancelled()).isFalse();
  }

  @Test
  void thePlayerWaitsTwoSecondsBetweenThrowsFromAnyGolem() {
    LivingLedge ledge = ready(1);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 1.5D, 0.5D);
    chargedJump();
    assertThat(bench.player.velocity().z()).isPositive();
    assertThat(ledge.cooldownMillis(1)).isEqualTo(2_000L);

    bench.player.setVelocity(Vec3.ZERO);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, -0.5D, 0.5D);
    chargedJump();
    assertThat(bench.player.velocity()).as("the player's own 2 s wait").isEqualTo(Vec3.ZERO);
    assertThat(bench.ready(ledge)).isFalse();
  }

  @Test
  void eachGolemWaitsOutItsOwnTime() {
    LivingLedge ledge = ready(1);
    PairCooldowns.set(ledge, 0L);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 1.5D, 0.5D);
    chargedJump();
    assertThat(bench.player.velocity().z()).isPositive();

    bench.player.setVelocity(Vec3.ZERO);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, -0.5D, 0.5D);
    chargedJump();
    assertThat(bench.player.velocity().z()).as("the second golem is still ready").isPositive();

    bench.player.setVelocity(Vec3.ZERO);
    chargedJump();
    assertThat(bench.player.velocity()).as("both golems wait out their own time").isEqualTo(Vec3.ZERO);
  }

  @Test
  void wallJumpLatchesOnAnOwnGolemAndTouchingOneRefillsTheLatches() {
    LivingLedge ledge = ready(1);
    takeOff();
    sky.wallRefreshes.put(bench.player.uuid(), 3);

    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 1.5D, 0.5D);
    move();
    assertThat(sky.wallRefreshes).as("touching the golem gives every latch back").doesNotContainKey(bench.player.uuid());

    sky.wallRefreshes.put(bench.player.uuid(), 3);
    move();
    assertThat(sky.wallRefreshes).as("once per airtime").containsKey(bench.player.uuid());

    AgilityWallLatch latch = new AgilityWallLatch(ledge, new ConcurrentHashMap<UUID, BlockRef>());
    BlockRef face = latch.findWall(bench.player);
    assertThat(face).isNotNull();
    latch.hold(bench.player, face);
    assertThat(latch.releaseScale(bench.player)).isCloseTo(1.25D, within(1.0E-9D));
    latch.release(bench.player);
  }

  @Test
  void anotherPlayersGolemIsNoLatchSurface() {
    LivingLedge ledge = ready(1);
    FakePlayer other = bench.platform.player("Other", 6.5D, SignatureBench.Y, 6.5D);
    rig.golem(other, GolemBody.IRON, GolemCoreType.GUARDIAN, 1.5D, 0.5D);
    bench.player.setOnGround(false);

    AgilityWallLatch latch = new AgilityWallLatch(ledge, new ConcurrentHashMap<UUID, BlockRef>());

    assertThat(latch.findWall(bench.player)).isNull();
  }

  @Test
  void theBraceKnocksMobsBackButNeverPlayersOrPets() {
    ready(1);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 1.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 3.0D, 0.5D);
    FakeLiving wolf = mob("wolf", 1.5D, 2.0D);
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(UUID.randomUUID());
    FakePlayer other = bench.platform.player("Other", 1.5D, SignatureBench.Y, -0.5D);
    other.setVelocity(Vec3.ZERO);

    chargedJump();

    assertThat(zombie.velocity().x()).isPositive();
    assertThat(wolf.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(other.velocity()).isEqualTo(Vec3.ZERO);
  }

  private EntityDamageEvent fall() {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), 6D, FinalDamage.IDENTITY));
  }

  private void takeOff() {
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    move();
    bench.player.setOnGround(false);
    move();
  }

  private void move() {
    Loc from = bench.player.location();
    Loc to = from.add(0D, 0D, 0.01D);
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
  }
}
