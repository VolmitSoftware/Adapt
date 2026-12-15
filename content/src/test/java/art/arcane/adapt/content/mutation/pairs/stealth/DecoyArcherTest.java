package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Ranged, first ability: Decoy Archer shoots your arrows at the mobs your decoy draws. */
class DecoyArcherTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id ARROW = Id.minecraft("arrow");

  @Test
  void theDecoyShootsOneOfYourArrowsAtAMobItDraws() {
    bench.ability("stealth", "ranged", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "ranged", AbilitySlot.FIRST, DecoyArcher.class)).isNotNull();
    bench.player.inventory().addItem(bench.platform.host().items().create(ARROW).copyWithAmount(10));
    StealthPairMob mob = StealthPairMob.at(bench.world, 6.5D, SignatureBench.Y, 0.5D);
    FakeLiving decoy = PairTests.decoy(bench);
    mob.setTarget(decoy);

    bench.advance(20);

    assertThat(bench.player.inventory().contains(ARROW, 10)).isFalse();
    assertThat(bench.player.inventory().contains(ARROW, 9)).isTrue();
  }

  @Test
  void losingTheOriginalTargetAbortsTheShotEvenIfAnotherMobAppears() {
    bench.ability("stealth", "ranged", AbilitySlot.FIRST, 1);
    bench.player.inventory().addItem(bench.platform.host().items().create(ARROW).copyWithAmount(3));
    StealthPairMob first = StealthPairMob.at(bench.world, 5.5D, SignatureBench.Y, 0.5D);
    FakeLiving decoy = PairTests.decoy(bench);
    first.setTarget(decoy);
    bench.advance(9);
    assertThat(StealthKit.actor(decoy).using(Hand.MAIN_HAND, Id.minecraft("bow"))).isTrue();
    first.remove();
    PairTests.mob(bench).setTarget(decoy);

    bench.advance(12);

    assertThat(bench.player.inventory().contains(ARROW, 3)).isTrue();
    assertThat(StealthKit.actor(decoy).using(Hand.MAIN_HAND, Id.minecraft("bow"))).isFalse();
  }

  @Test
  void aSwingInterruptsTheDrawWithoutSpendingAnArrow() {
    bench.ability("stealth", "ranged", AbilitySlot.FIRST, 1);
    bench.player.inventory().addItem(bench.platform.host().items().create(ARROW).copyWithAmount(3));
    StealthPairMob mob = PairTests.mob(bench);
    FakeLiving decoy = PairTests.decoy(bench);
    mob.setTarget(decoy);
    bench.advance(9);
    assertThat(StealthKit.actor(decoy).using(Hand.MAIN_HAND, Id.minecraft("bow"))).isTrue();
    StealthKit.actor(decoy).swing(Hand.MAIN_HAND);

    bench.advance(12);

    assertThat(bench.player.inventory().contains(ARROW, 3)).isTrue();
  }

  @Test
  void withoutArrowsTheDecoyDoesNotShoot() {
    bench.ability("stealth", "ranged", AbilitySlot.FIRST, 3);
    StealthPairMob mob = StealthPairMob.at(bench.world, 6.5D, SignatureBench.Y, 0.5D);
    FakeLiving decoy = PairTests.decoy(bench);
    mob.setTarget(decoy);

    bench.advance(41);

    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void aMobTheRegisteredDecoyLuresCountsAsDrawn() {
    UUID decoy = UUID.randomUUID();
    UUID owner = UUID.randomUUID();
    assertThat(DecoyArcher.draws(decoy, decoy, owner, false)).isTrue();
    assertThat(DecoyArcher.draws(null, decoy, owner, true)).isTrue();
    assertThat(DecoyArcher.draws(owner, decoy, owner, true)).isTrue();
    assertThat(DecoyArcher.draws(null, decoy, owner, false)).isFalse();
    assertThat(DecoyArcher.draws(UUID.randomUUID(), decoy, owner, true)).isFalse();
  }

  @Test
  void theLureBoxMatchesTheDecoyRadius() {
    assertThat(DecoyArcher.withinLure(5D, 0D, -5D, 6D)).isTrue();
    assertThat(DecoyArcher.withinLure(0D, 3D, 0D, 4D)).isTrue();
    assertThat(DecoyArcher.withinLure(7D, 0D, 0D, 6D)).isFalse();
    assertThat(DecoyArcher.withinLure(0D, 0D, 0D, 0D)).isFalse();
  }
}
