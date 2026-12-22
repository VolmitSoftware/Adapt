package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Axes, first ability: Knife-Hand makes bare-hand hits shred and cleave like an axe. */
class KnifeHandTest {
  private static final double PUNCH = 10D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedCueSpy cues;
  private SunderingCleave cleave;
  private FakeLiving target;
  private FakeLiving beside;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillAxes.class));
    cues = new UnarmedCueSpy();
    bench.player.holding(FakeItem.empty());
    target = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    beside = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 3.2D);
  }

  @AfterEach
  void stop() {
    cues.close();
    bench.close();
  }

  private KnifeHand learn(int level) {
    bench.ability("unarmed", "axes", AbilitySlot.FIRST, level);
    cleave = bench.upgrade("axes", SunderingCleave.class, 1);
    return bench.handler("unarmed", "axes", AbilitySlot.FIRST, KnifeHand.class);
  }

  private void punch(FakeLiving struck) {
    bench.kit.hit(bench.player, struck, PUNCH, false);
  }

  @Test
  void aPunchShredsTheTargetAndCleavesFortyPercentAtTheFirstLevel() {
    learn(1);

    punch(target);

    assertThat(cleave.stacks(bench.player, target)).isEqualTo(1);
    assertThat(beside.damageTaken()).isCloseTo(PUNCH * 0.4D, within(1.0E-9D));
    assertThat(cleave.stacks(bench.player, beside)).isEqualTo(1);
    assertThat(cues.sent("knife_hand")).isTrue();
  }

  @Test
  void theTopLevelCleavesSixtyPercent() {
    learn(3);

    punch(target);

    assertThat(beside.damageTaken()).isCloseTo(PUNCH * 0.6D, within(1.0E-9D));
  }

  @Test
  void theCleaveShareScalesWithTheAttackStrength() {
    learn(1);
    bench.player.attackStrength(0.5F, true);
    bench.adapt.post(new PrePlayerAttackEntityEvent(bench.player, target, true));

    punch(target);

    assertThat(beside.damageTaken()).isCloseTo(PUNCH * 0.4D * 0.5D, within(1.0E-6D));
  }

  @Test
  void theChargeIsReadBackFromTheDamageWhenNoSwingWasPosted() {
    assertThat(KnifeHand.inferred(1.6D, 4D)).isCloseTo(0.5F, within(1.0E-6F));
    assertThat(KnifeHand.inferred(4D, 4D)).isEqualTo(1F);
    assertThat(KnifeHand.inferred(0.8D, 4D)).isZero();
  }

  @Test
  void aSecondPunchWithinHalfASecondShredsButDoesNotCleave() {
    learn(1);

    punch(target);
    punch(target);

    assertThat(beside.damageTaken()).isCloseTo(PUNCH * 0.4D, within(1.0E-9D));
    assertThat(cleave.stacks(bench.player, target)).isEqualTo(2);

    bench.advance(10);
    punch(target);

    assertThat(beside.damageTaken()).isCloseTo(PUNCH * 0.8D, within(1.0E-9D));
  }

  @Test
  void theFirstLevelCleavesFourCreaturesAtMost() {
    learn(1);
    List<FakeLiving> crowd = new ArrayList<>(List.of(beside));
    for (int index = 0; index < 5; index++) {
      crowd.add(MutationKit.zombie(bench.world, -1.5D + index * 0.7D, SignatureBench.Y, 3.6D));
    }

    punch(target);

    long struck = crowd.stream().filter((FakeLiving living) -> living.damageTaken() > 0D).count();
    assertThat(struck).isEqualTo(4L);
  }

  @Test
  void playersInTheArcTakeHalfTheShare() {
    learn(1);
    FakePlayer rival = bench.platform.player("Rival", -0.5D, SignatureBench.Y, 3.2D);

    punch(target);

    assertThat(rival.damageTaken()).isCloseTo(PUNCH * 0.4D * 0.5D, within(1.0E-9D));
  }

  @Test
  void yourOwnPetsAreLeftOutOfTheArc() {
    learn(1);
    beside.setTameOwner(bench.player.uuid());

    punch(target);

    assertThat(beside.damageTaken()).isZero();
  }

  @Test
  void withoutSunderingCleaveThePunchDoesNothing() {
    bench.ability("unarmed", "axes", AbilitySlot.FIRST, 3);

    punch(target);

    assertThat(beside.damageTaken()).isZero();
    assertThat(cues.sent("knife_hand")).isFalse();
  }

  @Test
  void aHeldAxeIsNotAPunch() {
    learn(1);
    bench.player.holding(FakeItem.tool("iron_axe", 250));

    punch(target);

    assertThat(cues.sent("knife_hand")).isFalse();
  }

  @Test
  void theCleaveIsAbilityDamageSoItBuildsNoComboAndNeverRepeats() {
    learn(1);
    UnbrokenCombo combo = bench.upgrade("unarmed", UnbrokenCombo.class, 1);

    punch(target);

    assertThat(UnarmedKit.stacks(bench.player)).isEqualTo(1);
    assertThat(beside.damageTaken()).isCloseTo(PUNCH * 0.4D, within(1.0E-9D));
    assertThat(combo.getMaxStacks(1)).isGreaterThan(1);
  }
}
