package art.arcane.adapt.content.adaptation.agility.upgraded;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.content.adaptation.agility.AgilitySuperJump;
import art.arcane.adapt.content.adaptation.agility.AgilityWallJump;
import art.arcane.adapt.content.adaptation.kinetics.KineticsMeteorCadence;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.input.FakeBindings;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.AgilityDeclarations;
import art.arcane.adapt.content.skill.KineticsDeclarations;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Sneaking in mid-air is Skyrunner's jump and the mace dive's key; a press with a mace out belongs to the dive. */
class SkyrunnerDiveKeyTest {
  private static final double FALL = -0.5D;
  private static final int WALL_X = 1;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Skyrunner sky;
  private int ticks = 100;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillKinetics.class, SkillStealth.class));
  }

  @AfterEach
  void stop() {
    bench.close();
    FakeBindings.uninstall();
  }

  @Test
  void withAMaceTheSneakPressStartsCometsDiveAndKeepsTheCharge() {
    comet(3);
    mace();
    fall();

    press();

    assertDove();
    assertThat(stat("kinetics.comet.dives")).isEqualTo(1D);
  }

  @Test
  void withAMaceTheSneakPressStartsMeteorCadenceAndKeepsTheCharge() {
    cadence(3);
    mace();
    fall();

    press();

    assertDove();
    assertThat(stat("kinetics.meteor.dives")).isEqualTo(1D);
  }

  @Test
  void withAnythingElseInHandTheSneakPressJumps() {
    comet(3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    fall();

    press();

    assertJumped();
  }

  @Test
  void withoutADiveAMaceJumps() {
    bench.kit.mutate("agility", "kinetics");
    sky = bench.upgrade("agility", Skyrunner.class, 3);
    mace();
    fall();

    press();

    assertJumped();
  }

  @Test
  void anAutomaticDiveLeavesTheSneakPressToSkyrunner() {
    comet(3);
    automatic(Comet.ID);
    mace();
    fall();

    press();

    assertJumped();
  }

  @Test
  void anAutomaticMeteorCadenceLeavesTheSneakPressToSkyrunner() {
    cadence(3);
    automatic(KineticsMeteorCadence.ID);
    mace();
    fall();

    press();

    assertJumped();
  }

  @Test
  void aDiveOnItsOwnKeyLeavesTheSneakPressToSkyrunner() {
    rebound(KineticsDeclarations.METEOR_DIVE);
    mace();
    fall();

    press();

    assertJumped();
  }

  @Test
  void aJumpOnItsOwnKeyLeavesTheSneakPressToTheDive() {
    rebound(AgilityDeclarations.SUPER_JUMP);
    mace();
    fall();

    press();

    assertDove();
  }

  @Test
  void changingTheHeldItemInMidAirChangesWhoseThePressIs() {
    comet(3);
    mace();
    fall();
    int full = charges();

    press();
    release();
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    press();
    release();
    int afterTheJump = charges();
    mace();
    bench.player.setVelocity(new Vec3(0D, FALL, 0D));
    press();

    assertThat(full).isEqualTo(2);
    assertThat(afterTheJump).isEqualTo(1);
    assertThat(charges()).isEqualTo(1);
    assertThat(stat("agility.skyrunner.air-jumps")).isEqualTo(1D);
  }

  @Test
  void latchingOntoAWallWithAMaceStaysSkyrunnersAndTheDiveDoesNotPull() {
    comet(3);
    mace();
    fall();
    wall();

    press();
    for (int step = 0; step < 4; step++) {
      slide();
    }

    assertThat(sky.latch.latched(bench.player.uuid())).isTrue();
    assertThat(bench.player.velocity().y()).isGreaterThan(-0.1D);
    assertThat(stat("kinetics.comet.dives")).isZero();
  }

  @Test
  void anAutomaticDiveDoesNotPullALatchedPlayer() {
    comet(3);
    automatic(Comet.ID);
    mace();
    fall();
    wall();

    press();
    for (int step = 0; step < 4; step++) {
      slide();
    }

    assertThat(sky.latch.latched(bench.player.uuid())).isTrue();
    assertThat(bench.player.velocity().y()).isGreaterThan(-0.1D);
  }

  @Test
  void wallJumpHoldsAMaceBearerAgainstMeteorCadence() {
    AgilityWallJump wallJump = learn("agility", AgilityWallJump.ID, AgilityWallJump.class);
    learn("kinetics", KineticsMeteorCadence.ID, KineticsMeteorCadence.class);
    mace();
    bench.player.setOnGround(false);
    bench.player.setVelocity(new Vec3(0D, FALL, 0D));
    wall();

    press();
    for (int step = 0; step < 4; step++) {
      slide();
    }

    assertThat(wallJump.latchable(bench.player)).isTrue();
    assertThat(bench.player.velocity().y()).isGreaterThan(-0.1D);
    assertThat(stat("kinetics.meteor.dives")).isZero();
  }

  @Test
  void theDiveRunsAgainOnceThePlayerLeavesTheWall() {
    comet(3);
    mace();
    fall();
    wall();
    press();
    slide();
    bench.world.set(WALL_X, SignatureBench.Y, 0, "air");

    slide();
    slide();

    assertThat(sky.latch.latched(bench.player.uuid())).isFalse();
    assertThat(stat("kinetics.comet.dives")).isEqualTo(1D);
  }

  @Test
  void theGroundChargeOfTheHighJumpWorksWithAMace() {
    comet(3);
    mace();
    bench.player.setOnGround(true);

    press();
    bench.advance(2);

    assertThat(AgilitySuperJump.charging(bench.player)).isTrue();
    assertThat(bench.player.modifiers(Attributes.JUMP_STRENGTH)).isNotEmpty();
  }

  private void assertDove() {
    assertThat(charges()).isEqualTo(2);
    assertThat(stat("agility.skyrunner.air-jumps")).isZero();
    assertThat(bench.player.verticalMotions()).isEmpty();
    assertThat(bench.player.velocity().y()).isLessThan(FALL);
  }

  private void assertJumped() {
    assertThat(charges()).isEqualTo(1);
    assertThat(stat("agility.skyrunner.air-jumps")).isEqualTo(1D);
    assertThat(bench.player.velocity().y()).isPositive();
  }

  private void comet(int level) {
    bench.kit.mutate("agility", "kinetics");
    sky = bench.upgrade("agility", Skyrunner.class, 3);
    bench.upgrade("kinetics", Comet.class, level);
  }

  private void cadence(int level) {
    bench.kit.mutate("agility", "stealth");
    sky = bench.upgrade("agility", Skyrunner.class, 3);
    bench.profile.getData().getSkillLine("kinetics")
        .setAdaptation(bench.registry.getAdaptation(KineticsMeteorCadence.ID), level);
  }

  private <A> A learn(String skill, Id id, Class<A> type) {
    bench.profile.getData().getSkillLine(skill).setAdaptation(bench.registry.getAdaptation(id), 1);
    return type.cast(bench.registry.getAdaptation(id));
  }

  private void automatic(Id dive) {
    bench.profile.getData().getPreferences().set(dive.toString(), "control", "AUTOMATIC");
  }

  /** Starts over with a client that reports its keys and has moved {@code binding} off sneak. */
  private void rebound(Binding binding) {
    bench.close();
    FakeBindings bindings = FakeBindings.install();
    start();
    comet(3);
    bindings.rebind(binding);
  }

  private void mace() {
    bench.player.holding(FakeItem.tool("mace", 500));
  }

  /** Steps off the ground, which fills the charges, and falls. */
  private void fall() {
    bench.player.setOnGround(true);
    move(0D);
    bench.player.setOnGround(false);
    move(0D);
    bench.player.setVelocity(new Vec3(0D, FALL, 0D));
  }

  private void wall() {
    bench.world.set(WALL_X, SignatureBench.Y, 0, "stone");
  }

  private void slide() {
    move(-0.02D);
  }

  private void move(double fall) {
    bench.player.setTicksLived(++ticks);
    Loc from = bench.player.location();
    Loc to = from.add(0D, fall, 0D);
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
  }

  private void press() {
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
  }

  private void release() {
    bench.player.setSneaking(false);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, false));
  }

  private int charges() {
    return sky.charges.getOrDefault(bench.player.uuid(), 0);
  }

  private double stat(String key) {
    return bench.profile.getData().getStat(key);
  }
}
