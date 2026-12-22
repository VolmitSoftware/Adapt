package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Hunter leading Axes, third ability: Wild Turn answers a frenzy hit with a full turn of the axe. */
class WildTurnTest {
  private static final double SWING = 6D;

  @TempDir
  Path data;

  private HunterBench hunter;
  private HunterBench.Clock clock;
  private SunderingCleave cleave;
  private HunterMob front;
  private HunterMob behind;
  private List<AdaptEffectEvent> cues;
  private final List<BloodFrenzy.Grant> grants = new ArrayList<>();
  private Subscription frenzies = Subscription.NONE;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "axes", SkillAxes.class);
    clock = hunter.clock();
    hunter.bench.player.holding(FakeItem.tool("iron_axe", 250));
    hunter.bench.player.setHealth(10D);
    front = hunter.zombie(0.5D, 2.0D);
    behind = hunter.zombie(0.5D, -1.5D);
    cues = hunter.cues(HunterPairCues.WILD_TURN);
    frenzies = BloodFrenzy.onFrenzy(grants::add);
  }

  @AfterEach
  void stop() {
    frenzies.cancel();
    hunter.close();
  }

  private WildTurn learn(int level) {
    hunter.learn(AbilitySlot.THIRD, level);
    cleave = hunter.bench.upgrade("axes", SunderingCleave.class, 1);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    return hunter.bench.handler("hunter", "axes", AbilitySlot.THIRD, WildTurn.class);
  }

  private int max() {
    return cleave.getMaxStacks(cleave.getActiveLevel(hunter.bench.player));
  }

  private void swing() {
    hunter.hit(front, SWING);
    hunter.bench.advance(2);
  }

  @Test
  void aFrenzyHitArmsATurnThatReachesBehindAtLevelOne() {
    WildTurn turn = learn(1);

    hunter.struckBy(behind, 2D);
    boolean armed = turn.armed(hunter.bench.player);
    swing();

    assertThat(grants).isNotEmpty();
    assertThat(armed).isTrue();
    assertThat(behind.damageTaken()).isCloseTo(SWING * 0.9D, within(1.0E-9D));
    assertThat(cleave.stacks(hunter.bench.player, behind)).isEqualTo(max());
    assertThat(cleave.stacks(hunter.bench.player, front)).isEqualTo(max());
    assertThat(turn.armed(hunter.bench.player)).isFalse();
    assertThat(cues).hasSize(1);
  }

  @Test
  void theLevelWidensTheTurnAndRaisesItsShare() {
    learn(3);
    HunterMob far = hunter.zombie(4.5D, -1.5D);

    hunter.struckBy(behind, 2D);
    swing();

    assertThat(behind.damageTaken()).isCloseTo(SWING * 1.1D, within(1.0E-9D));
    assertThat(far.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void withoutAFrenzyTheSwingStaysAForwardCleave() {
    learn(3);

    swing();

    assertThat(behind.damageTaken()).isZero();
    assertThat(cues).isEmpty();
  }

  @Test
  void aFrenzyWithoutAnAxeInHandDoesNotArm() {
    WildTurn turn = learn(3);
    hunter.bench.player.holding(FakeItem.tool("iron_sword", 250));

    hunter.struckBy(behind, 2D);

    assertThat(grants).isNotEmpty();
    assertThat(turn.armed(hunter.bench.player)).isFalse();
  }

  @Test
  void theTurnLapsesAfterTheWindow() {
    learn(3);

    hunter.struckBy(behind, 2D);
    clock.advance(2_100L);
    swing();

    assertThat(behind.damageTaken()).isZero();
  }

  @Test
  void aSecondFrenzyInsideTheCooldownDoesNotArm() {
    WildTurn turn = learn(1);
    hunter.struckBy(behind, 2D);
    swing();
    int before = grants.size();

    turn.frenzied(new BloodFrenzy.Grant(hunter.bench.player, behind, 1, 1D, 0D, 100, BloodFrenzy.Cause.STRUCK,
        System.currentTimeMillis()));

    assertThat(grants.size()).isEqualTo(before);
    assertThat(hunter.bench.ready(turn)).isFalse();
    assertThat(turn.armed(hunter.bench.player)).isFalse();
    assertThat(turn.cooldownMillis(1)).isEqualTo(8_000L);
    assertThat(turn.cooldownMillis(3)).isEqualTo(5_000L);
  }

  @Test
  void aPlayerInTheTurnTakesThePlayerShareAndOneShredStack() {
    learn(1);
    FakePlayer rival = hunter.bench.platform.player("Rival", -1.5D, SignatureBench.Y, 0.5D);

    hunter.struckBy(behind, 2D);
    swing();

    assertThat(rival.damageTaken()).isCloseTo(SWING * 0.9D * 0.75D, within(1.0E-9D));
    assertThat(cleave.stacks(hunter.bench.player, rival)).isEqualTo(1);
  }
}
