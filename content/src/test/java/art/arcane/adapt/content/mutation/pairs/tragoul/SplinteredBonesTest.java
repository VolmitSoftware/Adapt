package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.tragoul.TragoulNova;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Axes, first ability: Splintered Bones makes shredded corpses burst harder and pass the shred on. */
class SplinteredBonesTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private PlagueNova plague;
  private SunderingCleave cleave;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillAxes.class));
    bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private SplinteredBones learn(int level) {
    bench.ability("tragoul", "axes", AbilitySlot.FIRST, level);
    plague = bench.upgrade("tragoul", PlagueNova.class, 1);
    cleave = bench.upgrade("axes", SunderingCleave.class, 1);
    return bench.handler("tragoul", "axes", AbilitySlot.FIRST, SplinteredBones.class);
  }

  private OverflowHealMob mob(double x, double z) {
    return OverflowHealBench.hunter(bench, x, z);
  }

  /** The kill, then the burst Plague Nova requests for it; the fake mob reports no killer, so the request is made here. */
  private void die(OverflowHealMob corpse) {
    NovaTestKit.kill(bench, corpse);
    plague.burst(bench.player, corpse);
  }

  private double burstDamage(int stacksOnCorpse) {
    OverflowHealMob corpse = mob(0.5D, 3.5D);
    OverflowHealMob bystander = mob(0.5D, 5.5D);
    if (stacksOnCorpse > 0) {
      cleave.shred(bench.player, corpse, stacksOnCorpse);
    }
    die(corpse);
    bench.advance(15);
    return bystander.damageTaken();
  }

  @Test
  void aCorpseBurstsHarderForEachShredStack() {
    learn(1);
    int held = Math.min(2, cleave.getMaxStacks(1));
    double base = plague.getNovaDamage(1, 20D);

    assertThat(burstDamage(held)).isCloseTo(base * (1D + 0.15D * held), within(1.0E-6D));
  }

  @Test
  void theLevelRaisesTheBonusPerStack() {
    learn(3);
    int held = Math.min(2, cleave.getMaxStacks(1));

    assertThat(burstDamage(held)).isCloseTo(plague.getNovaDamage(1, 20D) * (1D + 0.25D * held), within(1.0E-6D));
  }

  @Test
  void aCorpseWithoutShredBurstsAtTheBaseDamage() {
    learn(3);

    assertThat(burstDamage(0)).isCloseTo(plague.getNovaDamage(1, 20D), within(1.0E-6D));
  }

  @Test
  void everyMobTheNovaHitsGetsTheCorpsesStacks() {
    learn(1);
    OverflowHealMob corpse = mob(0.5D, 3.5D);
    OverflowHealMob near = mob(0.5D, 5.5D);
    OverflowHealMob other = mob(1.5D, 4.5D);
    cleave.shred(bench.player, corpse, 2);
    int carried = cleave.stacks(bench.player, corpse);

    die(corpse);
    bench.advance(15);

    assertThat(carried).isPositive();
    assertThat(cleave.stacks(bench.player, near)).isEqualTo(carried);
    assertThat(cleave.stacks(bench.player, other)).isEqualTo(carried);
  }

  @Test
  void passedStacksNeverPassSunderingCleavesCap() {
    learn(3);
    OverflowHealMob corpse = mob(0.5D, 3.5D);
    OverflowHealMob near = mob(0.5D, 5.5D);
    cleave.shred(bench.player, corpse, 50);

    die(corpse);
    bench.advance(15);

    assertThat(cleave.stacks(bench.player, near)).isLessThanOrEqualTo(cleave.getMaxStacks(1));
    assertThat(cleave.stacks(bench.player, near)).isEqualTo(cleave.stacks(bench.player, corpse));
  }

  @Test
  void aCorpseTheNovaAlreadyStampedDoesNotBurstAgain() {
    learn(1);
    OverflowHealMob corpse = mob(0.5D, 3.5D);
    OverflowHealMob near = mob(0.5D, 5.5D);
    cleave.shred(bench.player, corpse, 2);
    corpse.data().set(TragoulNova.NOVA_KEY, System.currentTimeMillis());

    die(corpse);
    bench.advance(15);

    assertThat(near.damageTaken()).isEqualTo(0D);
    assertThat(cleave.stacks(bench.player, near)).isZero();
  }

  @Test
  void aBlockingPlayerLosesTheShieldFromLevelTwo() {
    learn(2);
    FakePlayer blocker = bench.platform.player("Blocker", 3.5D, SignatureBench.Y, 3.5D);
    blocker.setBlocking(true);

    NovaTestKit.novaHit(bench, blocker, 4D);
    bench.advance(1);

    assertThat(blocker.cooldownTicks(Id.minecraft("shield"))).isGreaterThanOrEqualTo(60);
  }

  @Test
  void theFirstLevelLeavesTheShieldUp() {
    learn(1);
    FakePlayer blocker = bench.platform.player("Blocker", 3.5D, SignatureBench.Y, 3.5D);
    blocker.setBlocking(true);

    NovaTestKit.novaHit(bench, blocker, 4D);
    bench.advance(1);

    assertThat(blocker.cooldownTicks(Id.minecraft("shield"))).isZero();
  }

  @Test
  void aPlayerNotBlockingKeepsTheShield() {
    learn(3);
    FakePlayer walker = bench.platform.player("Walker", 3.5D, SignatureBench.Y, 3.5D);

    NovaTestKit.novaHit(bench, walker, 4D);
    bench.advance(1);

    assertThat(walker.cooldownTicks(Id.minecraft("shield"))).isZero();
  }

  @Test
  void theStatLinesNameTheBonusAndTheShield() {
    SplinteredBones bones = learn(2);
    StatLines first = new StatLines();
    StatLines second = new StatLines();

    bones.addSignatureStats(1, first);
    bones.addSignatureStats(2, second);

    assertThat(first.lines().get(0)).contains("15%");
    assertThat(second.lines().get(0)).contains("20%");
    assertThat(first.lines().get(1)).contains("Off");
    assertThat(second.lines().get(1)).contains("On");
  }
}
