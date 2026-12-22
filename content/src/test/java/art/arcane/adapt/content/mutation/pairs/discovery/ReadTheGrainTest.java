package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.discovery.InsightReads;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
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

/** Discovery leading Axes, second ability: Read the Grain lands every shred stack on a read target's first hit. */
class ReadTheGrainTest {
  private static final double HIT = 6D;
  private static final long HOLD = 500L;
  /** Sundering Cleave's own shred duration. */
  private static final int SUNDER_TICKS = 120;

  @TempDir
  Path data;

  private SignatureBench bench;
  private SunderingCleave cleave;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillAxes.class));
    bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aReadThenAnAxeHitLandsTheFullCap() {
    learn(1);
    FakeLiving brute = zombie(0.5D, 2.5D);
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "read_the_grain");
    read(brute, 0L);

    hit(brute);

    assertThat(cleave.stacks(bench.player, brute)).isEqualTo(cleave.getMaxStacks(1));
    assertThat(cues).hasSize(1);
  }

  @Test
  void anUnreadHitLandsOneStack() {
    learn(1);
    FakeLiving brute = zombie(0.5D, 2.5D);

    hit(brute);

    assertThat(cleave.stacks(bench.player, brute)).isEqualTo(1);
  }

  @Test
  void theReadShredOutlastsSunderingCleavesOwnAndThenFades() {
    learn(1);
    FakeLiving brute = zombie(0.5D, 2.5D);
    read(brute, 0L);
    hit(brute);

    bench.advance(SUNDER_TICKS + 5);
    assertThat(cleave.stacks(bench.player, brute)).isEqualTo(cleave.getMaxStacks(1));

    bench.advance(160);
    assertThat(cleave.stacks(bench.player, brute)).isZero();
  }

  @Test
  void theShredLastsLongerAtHigherLevels() {
    ReadTheGrain grain = learn(1);

    assertThat(grain.shredTicks(1)).isEqualTo(160);
    assertThat(grain.shredTicks(2)).isEqualTo(200);
    assertThat(grain.shredTicks(3)).isEqualTo(240);
  }

  @Test
  void atLevelTwoTheArcTargetsTakeTwoStacks() {
    learn(2);
    FakeLiving brute = zombie(0.5D, 2.5D);
    FakeLiving beside = zombie(1.5D, 3.0D);
    read(brute, 0L);

    hit(brute);

    assertThat(cleave.stacks(bench.player, beside)).isEqualTo(2);
  }

  @Test
  void atLevelOneTheArcTargetsTakeOneStack() {
    learn(1);
    FakeLiving brute = zombie(0.5D, 2.5D);
    FakeLiving beside = zombie(1.5D, 3.0D);
    read(brute, 0L);

    hit(brute);

    assertThat(cleave.stacks(bench.player, beside)).isEqualTo(1);
  }

  @Test
  void atLevelThreeTheAxeHitsHarderOnlyWhileTheTargetIsAtFullShred() {
    learn(3);
    FakeLiving brute = zombie(0.5D, 2.5D);
    read(brute, 0L);
    hit(brute);

    assertThat(hit(brute).damage()).isCloseTo(HIT * 1.2D, within(1.0E-6D));

    cleave.reset(brute);
    assertThat(hit(brute).damage()).isCloseTo(HIT, within(1.0E-6D));
  }

  @Test
  void aPlayerTakesTwoStacksAtMost() {
    learn(3);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);
    rival.setAttributeBase(Attributes.ARMOR, 10D);
    read(rival, 0L);

    hit(rival);

    assertThat(cleave.getMaxStacks(3)).isGreaterThan(2);
    assertThat(cleave.stacks(bench.player, rival)).isEqualTo(2);
  }

  @Test
  void aReadOlderThanEightSecondsHasExpired() {
    learn(1);
    FakeLiving brute = zombie(0.5D, 2.5D);
    read(brute, 9000L);

    hit(brute);

    assertThat(cleave.stacks(bench.player, brute)).isEqualTo(1);
  }

  @Test
  void oneTargetCannotBeReadOpenAgainForTwelveSeconds() {
    learn(1);
    FakeLiving brute = zombie(0.5D, 2.5D);
    read(brute, 0L);
    hit(brute);
    cleave.reset(brute);
    bench.advance(1);

    read(brute, 0L);
    hit(brute);

    assertThat(cleave.stacks(bench.player, brute)).isEqualTo(1);
  }

  @Test
  void deathLiftsTheShred() {
    learn(1);
    FakeLiving brute = zombie(0.5D, 2.5D);
    read(brute, 0L);
    hit(brute);

    bench.adapt.post(new EntityDeathEvent(brute, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        List.of(), 0));

    assertThat(cleave.stacks(bench.player, brute)).isZero();
  }

  private ReadTheGrain learn(int level) {
    bench.ability("discovery", "axes", AbilitySlot.SECOND, level);
    cleave = bench.upgrade("axes", SunderingCleave.class, level);
    return bench.handler("discovery", "axes", AbilitySlot.SECOND, ReadTheGrain.class);
  }

  /** An Insight read of {@code target} that finished {@code agoMillis} ago. */
  private void read(LivingRef target, long agoMillis) {
    long now = AdaptApi.clock().millis() - agoMillis;
    InsightReads.observe(bench.player, target, now - HOLD, HOLD);
    InsightReads.observe(bench.player, target, now, HOLD);
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = MutationKit.zombie(bench.world, x, SignatureBench.Y, z);
    zombie.setAttributeBase(Attributes.ARMOR, 10D);
    return zombie;
  }

  private EntityDamageByEntityEvent hit(LivingRef target) {
    EntityDamageByEntityEvent event = bench.adapt.post(new EntityDamageByEntityEvent(target, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), HIT, false, FinalDamage.IDENTITY));
    bench.advance(1);
    return event;
  }
}
