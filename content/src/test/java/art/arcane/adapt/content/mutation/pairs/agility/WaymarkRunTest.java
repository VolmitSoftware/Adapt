package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Discovery, second ability: Waymark Run carries a sprint toward a pinned Atlas place at top speed. */
class WaymarkRunTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Omniscience omniscience;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sprintingTowardAPinFillsTheRampFromTheFirstStep() {
    learn(1);
    pin(0.5D, 200D);

    pulse();

    assertThat(filledUntil()).isGreaterThan(System.currentTimeMillis());
    assertThat(share("ceilingBonuses", AgilityMoves.slipstream())).isCloseTo(0.15D, within(1.0E-9D));
    assertThat(share("rollBonuses", AgilityMoves.untouchable())).isCloseTo(0.25D, within(1.0E-9D));
  }

  @Test
  void theLevelRaisesTheCeilingAndTheRollHeight() {
    learn(3);
    pin(0.5D, 200D);

    pulse();

    assertThat(share("ceilingBonuses", AgilityMoves.slipstream())).isCloseTo(0.35D, within(1.0E-9D));
    assertThat(share("rollBonuses", AgilityMoves.untouchable())).isCloseTo(0.6D, within(1.0E-9D));
  }

  @Test
  void turningAwayForThreeSecondsEndsTheRun() {
    learn(2);
    pin(0.5D, 200D);
    pulse();

    face(180F);
    for (int pulse = 0; pulse < 2; pulse++) {
      bench.advance(20);
      pulse();
    }
    double during = share("ceilingBonuses", AgilityMoves.slipstream());
    for (int pulse = 0; pulse < 2; pulse++) {
      bench.advance(20);
      pulse();
    }

    assertThat(during).isCloseTo(0.25D, within(1.0E-9D));
    assertThat(share("ceilingBonuses", AgilityMoves.slipstream())).isZero();
    assertThat(share("rollBonuses", AgilityMoves.untouchable())).isZero();
  }

  @Test
  void aDestinationWithinSixtyFourBlocksDoesNothing() {
    learn(3);
    pin(0.5D, 40D);

    pulse();

    assertThat(share("ceilingBonuses", AgilityMoves.slipstream())).isZero();
    assertThat(filledUntil()).isZero();
  }

  @Test
  void aPinBehindYouDoesNothing() {
    learn(3);
    pin(0.5D, -200D);

    pulse();

    assertThat(share("ceilingBonuses", AgilityMoves.slipstream())).isZero();
  }

  @Test
  void dashesCostNoHungerOnlyDuringTheRun() {
    learn(1);
    pin(0.5D, 200D);
    pulse();
    long during = freeHungerUntil();

    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 150D));
    bench.advance(20);
    pulse();

    assertThat(during).isGreaterThan(System.currentTimeMillis());
    assertThat(freeHungerUntil()).isLessThanOrEqualTo(System.currentTimeMillis());
    assertThat(share("ceilingBonuses", AgilityMoves.slipstream())).isZero();
  }

  @Test
  void theRaisedCeilingStaysUnderTheCombinedMovementCap() throws ReflectiveOperationException {
    learn(3);
    pin(0.5D, 200D);
    pulse();
    Slipstream stream = AgilityMoves.slipstream();
    stream.ceilingBonus(bench.player.uuid(), Id.adapt("test/other_source"), 1.4D);

    Method ceiling = Slipstream.class.getDeclaredMethod("ceiling", UUID.class, int.class);
    ceiling.setAccessible(true);
    double total = (Double) ceiling.invoke(stream, bench.player.uuid(), stream.getActiveLevel(bench.player));

    assertThat(share("ceilingBonuses", stream)).isGreaterThan(1.5D);
    assertThat(total).isCloseTo(1.5D, within(1.0E-9D));
  }

  @Test
  void walkingTowardThePinStartsNoRun() {
    learn(3);
    pin(0.5D, 200D);
    bench.player.setSprinting(false);

    AgilityParents.move(bench);

    assertThat(share("ceilingBonuses", AgilityMoves.slipstream())).isZero();
  }

  private void pulse() {
    bench.player.setSprinting(true);
    AgilityParents.move(bench);
  }

  private void face(float yaw) {
    Loc at = bench.player.location();
    bench.player.moveTo(new Loc(at.world(), at.x(), at.y(), at.z(), yaw, 0F));
  }

  private void pin(double x, double z) {
    assertThat(omniscience.pinPoint(bench.player, new Loc(bench.world, x, SignatureBench.Y, z), Text.literal("Camp"))).isTrue();
  }

  private long filledUntil() {
    Long until = (Long) ((Map<?, ?>) CraftingGear.field(AgilityMoves.slipstream(), "filledUntil")).get(bench.player.uuid());
    return until == null ? 0L : until;
  }

  private long freeHungerUntil() {
    Skyrunner sky = AgilityMoves.skyrunner();
    Long until = (Long) ((Map<?, ?>) CraftingGear.field(sky, "freeHungerUntil")).get(bench.player.uuid());
    return until == null ? 0L : until;
  }

  private double share(String field, Object owner) {
    Map<?, ?> shares = (Map<?, ?>) CraftingGear.field(owner, field);
    Map<?, ?> mine = (Map<?, ?>) shares.get(bench.player.uuid());
    return mine == null ? 0D : mine.values().stream().mapToDouble((Object v) -> (Double) v).sum();
  }

  private void learn(int level) {
    bench.ability("agility", "discovery", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
    omniscience = AgilityParents.learn(bench, "discovery", Omniscience.class, 3);
  }
}
