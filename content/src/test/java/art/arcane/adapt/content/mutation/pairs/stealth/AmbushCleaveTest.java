package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Axes, first ability: Ambush Cleave spreads an unseen axe hit to the creatures in front of you. */
class AmbushCleaveTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anUnseenAxeHitSpreadsToACreatureBesideTheTarget() {
    bench.ability("stealth", "axes", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "axes", AbilitySlot.FIRST, AmbushCleave.class)).isNotNull();
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("iron_axe")));
    PairTests.unseen(bench);
    StealthPairMob target = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    StealthPairMob beside = StealthPairMob.at(bench.world, 1.5D, SignatureBench.Y, 2.5D);

    bench.kit.hit(bench.player, target, 4D, false);

    assertThat(beside.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void aSeenHitOrACreatureBehindYouIsSpared() {
    bench.ability("stealth", "axes", AbilitySlot.FIRST, 3);
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("iron_axe")));
    StealthPairMob target = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    StealthPairMob beside = StealthPairMob.at(bench.world, 1.5D, SignatureBench.Y, 2.5D);
    bench.kit.hit(bench.player, target, 4D, false);
    assertThat(beside.damageTaken()).as("seen").isZero();

    PairTests.unseen(bench);
    StealthPairMob behind = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, -1.5D);
    bench.kit.hit(bench.player, target, 4D, false);
    assertThat(behind.damageTaken()).as("behind").isZero();
  }

  @Test
  void aHigherLevelSpreadsMoreAndReachesMoreCreatures() {
    bench.ability("stealth", "axes", AbilitySlot.FIRST, 1);
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("iron_axe")));
    PairTests.unseen(bench);
    StealthPairMob target = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    List<StealthPairMob> beside = List.of(StealthPairMob.at(bench.world, 1.5D, SignatureBench.Y, 2.5D),
        StealthPairMob.at(bench.world, -0.5D, SignatureBench.Y, 2.5D), StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 3.5D),
        StealthPairMob.at(bench.world, 1.5D, SignatureBench.Y, 3.5D));
    bench.kit.hit(bench.player, target, 4D, false);
    double first = beside.get(0).damageTaken();
    long hitFirst = beside.stream().filter((StealthPairMob mob) -> mob.damageTaken() > 0D).count();
    assertThat(hitFirst).as("most others at level 1").isEqualTo(2L);

    bench.kit.learn("stealth", "axes", AbilitySlot.FIRST, 3);
    bench.kit.hit(bench.player, target, 4D, false);
    long hitThird = beside.stream().filter((StealthPairMob mob) -> mob.damageTaken() > 0D).count();

    assertThat(hitThird).as("most others at level 3").isEqualTo(4L);
    assertThat(beside.get(0).damageTaken()).isGreaterThan(first * 2D);
  }

  @Test
  void eachCleavedCreatureGetsTheBarkArcCue() {
    bench.ability("stealth", "axes", AbilitySlot.FIRST, 1);
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("iron_axe")));
    PairTests.unseen(bench);
    StealthPairMob target = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    StealthPairMob beside = StealthPairMob.at(bench.world, 1.5D, SignatureBench.Y, 2.5D);
    List<AdaptEffectEvent> cues = StealthCueLog.cues(bench, "ambush_cleave");

    bench.kit.hit(bench.player, target, 4D, false);

    assertThat(beside.damageTaken()).isGreaterThan(0D);
    assertThat(cues).hasSize(1);
  }
}
