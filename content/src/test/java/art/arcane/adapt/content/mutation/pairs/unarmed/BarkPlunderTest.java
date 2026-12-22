package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.TitanFists;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Axes, second ability: Bark Plunder wears the armor your fists strip. */
class BarkPlunderTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedCueSpy cues;
  private BarkPlunder plunder;
  private FakeLiving brute;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillAxes.class));
    cues = new UnarmedCueSpy();
    bench.player.holding(FakeItem.empty());
    brute = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    brute.setAttributeBase(Attributes.ARMOR, 20D);
  }

  @AfterEach
  void stop() {
    cues.close();
    bench.close();
  }

  private void learn(int level) {
    bench.ability("unarmed", "axes", AbilitySlot.SECOND, level);
    plunder = bench.handler("unarmed", "axes", AbilitySlot.SECOND, BarkPlunder.class);
  }

  private void punch(FakeLiving target, int times) {
    for (int i = 0; i < times; i++) {
      bench.kit.hit(bench.player, target, 4D, false);
    }
  }

  private static double armor(LivingRef living) {
    return AdaptAttributeService.get().value(living, Attributes.ARMOR);
  }

  @Test
  void aPunchMovesOneArmorPointFromTheTargetToYouAtTheFirstLevel() {
    learn(1);
    double mine = armor(bench.player);

    punch(brute, 1);

    assertThat(armor(brute)).isCloseTo(19D, within(1.0E-9D));
    assertThat(armor(bench.player)).isCloseTo(mine + 1D, within(1.0E-9D));
    assertThat(cues.sent("bark_plunder")).isTrue();
  }

  @Test
  void theTopLevelMovesTwoPointsAHit() {
    learn(3);

    punch(brute, 1);

    assertThat(plunder.held(bench.player)).isCloseTo(2D, within(1.0E-9D));
    assertThat(armor(brute)).isCloseTo(18D, within(1.0E-9D));
  }

  @Test
  void anUnarmoredCreatureGivesNothing() {
    learn(3);
    FakeLiving bare = MutationKit.zombie(bench.world, -0.5D, SignatureBench.Y, 2.5D);
    bare.setAttributeBase(Attributes.ARMOR, 0D);

    punch(bare, 3);

    assertThat(plunder.held(bench.player)).isZero();
    assertThat(cues.sent("bark_plunder")).isFalse();
  }

  @Test
  void oneCreatureLosesAtMostTheTargetCapAndFurtherHitsOnlyRefresh() {
    learn(1);

    punch(brute, 10);

    assertThat(armor(brute)).isCloseTo(14D, within(1.0E-9D));
    assertThat(plunder.held(bench.player)).isCloseTo(6D, within(1.0E-9D));
    bench.advance(100);
    punch(brute, 1);
    assertThat(armor(brute)).isCloseTo(14D, within(1.0E-9D));
  }

  @Test
  void theHeldArmorStopsAtTheCap() {
    learn(1);
    FakeLiving second = MutationKit.zombie(bench.world, -0.5D, SignatureBench.Y, 2.5D);
    second.setAttributeBase(Attributes.ARMOR, 20D);

    punch(brute, 6);
    punch(second, 3);

    assertThat(plunder.held(bench.player)).isCloseTo(6D, within(1.0E-9D));
    assertThat(armor(second)).isCloseTo(17D, within(1.0E-9D));
  }

  @Test
  void thePlunderFadesAPointASecondAfterFourSecondsWithoutAHit() {
    learn(1);
    double mine = armor(bench.player);
    punch(brute, 3);

    bench.advance(60);
    assertThat(plunder.held(bench.player)).isCloseTo(3D, within(1.0E-9D));
    bench.advance(21);
    assertThat(plunder.held(bench.player)).isCloseTo(2D, within(1.0E-9D));
    bench.advance(20);
    assertThat(plunder.held(bench.player)).isCloseTo(1D, within(1.0E-9D));
    bench.advance(60);
    assertThat(plunder.held(bench.player)).isZero();
    assertThat(armor(bench.player)).isCloseTo(mine, within(1.0E-9D));
  }

  @Test
  void playersLoseHalfAHitAndAtMostHalfTheCap() {
    learn(1);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);
    rival.setAttributeBase(Attributes.ARMOR, 20D);

    punch(rival, 1);
    assertThat(armor(rival)).isCloseTo(19.5D, within(1.0E-9D));

    punch(rival, 10);
    assertThat(armor(rival)).isCloseTo(17D, within(1.0E-9D));
    assertThat(plunder.held(bench.player)).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void shredStacksCountTowardTheCapsAndGiveTheArmorTheyRemoved() {
    learn(3);
    SunderingCleave cleave = bench.upgrade("axes", SunderingCleave.class, 1);
    double perStack = cleave.getShredPerStack(1);

    cleave.shred(bench.player, brute, 1);

    assertThat(plunder.held(bench.player)).isCloseTo(perStack, within(1.0E-9D));
    punch(brute, 10);
    assertThat(plunder.held(bench.player)).isCloseTo(12D, within(1.0E-9D));
    assertThat(armor(brute)).isCloseTo(20D - 12D, within(1.0E-9D));
  }

  @Test
  void glassCannonStillSeesYouUnarmored() {
    learn(3);
    TitanFists titan = bench.upgrade("unarmed", TitanFists.class, 1);
    double naked = titan.punchDamage(bench.player);

    punch(brute, 5);

    assertThat(plunder.held(bench.player)).isGreaterThan(0D);
    assertThat(titan.punchDamage(bench.player)).isCloseTo(naked, within(1.0E-9D));
  }

  @Test
  void thePlunderComesOffOnDeathAndLogout() {
    learn(1);
    double mine = armor(bench.player);
    punch(brute, 3);

    bench.adapt.post(new PlayerDeathEvent(bench.player, null, null, null, DamageCause.FALL, List.of(), 0, false, false, 0, 0, 0));
    assertThat(plunder.held(bench.player)).isZero();
    assertThat(armor(bench.player)).isCloseTo(mine, within(1.0E-9D));

    punch(brute, 2);
    bench.adapt.post(new PlayerQuitEvent(bench.player));
    assertThat(plunder.held(bench.player)).isZero();
    assertThat(armor(bench.player)).isCloseTo(mine, within(1.0E-9D));
  }

  @Test
  void yourOwnPetGivesNothing() {
    learn(1);
    brute.setTameOwner(bench.player.uuid());

    punch(brute, 2);

    assertThat(plunder.held(bench.player)).isZero();
  }
}
