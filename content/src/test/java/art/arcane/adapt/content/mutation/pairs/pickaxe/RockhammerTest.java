package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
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

/** Pickaxes leading Kinetics, second ability: Rockhammer stores momentum from mining and spends it as a grounded smash. */
class RockhammerTest {
  private static final float EXACT = 1.0E-5F;

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;
  private int mined;
  private FakeItem pickaxe;
  private final FakeItem mace = FakeItem.tool("mace", 500);

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillKinetics.class));
    bench.kit.mutate("pickaxe", "kinetics");
    pickaxe = PickaxeKit.pickaxe(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private Rockhammer learn(int level) {
    bench.kit.learn("pickaxe", "kinetics", AbilitySlot.SECOND, level);
    return bench.handler("pickaxe", "kinetics", AbilitySlot.SECOND, Rockhammer.class);
  }

  @Test
  void eachNaturalBlockAddsOneMomentumAndTheReleaseCountsItsQuarterAsBlocks() {
    Rockhammer hammer = learn(1);
    mine(9);

    assertThat(hammer.momentum(bench.player)).isEqualTo(9D);
    assertThat(release(zombie)).isCloseTo(2.25F, within(EXACT));
  }

  @Test
  void bonusBreaksAddAQuarterEach() {
    Rockhammer hammer = learn(1);
    for (int index = 0; index < 40; index++) {
      bonus();
    }

    assertThat(hammer.momentum(bench.player)).isCloseTo(10D, within(1.0E-9D));
    assertThat(release(zombie)).isCloseTo(2.5F, within(EXACT));
  }

  @Test
  void theCapGrowsWithTheLevel() {
    Rockhammer hammer = learn(1);
    mine(60);
    assertThat(hammer.momentum(bench.player)).isEqualTo(24D);

    learn(2);
    mine(60);
    assertThat(hammer.momentum(bench.player)).isEqualTo(32D);

    learn(3);
    mine(60);
    assertThat(hammer.momentum(bench.player)).isEqualTo(40D);
    assertThat(release(zombie)).isCloseTo(10F, within(EXACT));
  }

  @Test
  void aReleaseNeedsEightMomentum() {
    learn(1);
    mine(7);

    assertThat(release(zombie)).isZero();

    mine(1);
    assertThat(release(zombie)).isCloseTo(2F, within(EXACT));
  }

  @Test
  void aReleaseNeedsTheGroundAndTheMomentumWaits() {
    learn(1);
    mine(12);
    bench.player.setOnGround(false);

    assertThat(release(zombie)).isZero();

    bench.player.setOnGround(true);
    assertThat(release(zombie)).isCloseTo(3F, within(EXACT));
  }

  @Test
  void aReleaseNeedsTheMaceInHand() {
    learn(1);
    mine(12);
    bench.player.holding(FakeItem.tool("diamond_sword", 1561));

    assertThat(attack(zombie)).isZero();
  }

  @Test
  void againstAPlayerTheSmashCountsAtMostFourBlocks() {
    learn(3);
    mine(60);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2D);

    assertThat(release(rival)).isCloseTo(4F, within(EXACT));
  }

  @Test
  void aSecondReleaseWaitsOutTheGapAndNeedsNewMomentum() {
    Rockhammer hammer = learn(1);
    mine(20);
    release(zombie);
    bench.kit.hit(bench.player, zombie, 6D, false);

    assertThat(hammer.cooldownMillis(1)).isEqualTo(4_000L);
    assertThat(bench.ready(hammer)).isFalse();
    mine(20);
    assertThat(release(zombie)).isZero();
  }

  @Test
  void theMomentumIsSpentEvenWhenTheHitNeverLands() {
    Rockhammer hammer = learn(1);
    mine(20);

    release(zombie);

    assertThat(hammer.momentum(bench.player)).isZero();
  }

  @Test
  void momentumFadesTwentySecondsAfterTheLastBlock() {
    Rockhammer hammer = learn(1);
    mine(20);
    bench.advance(20 * 19);
    assertThat(hammer.momentum(bench.player)).isEqualTo(20D);

    bench.advance(20 * 2);

    assertThat(hammer.momentum(bench.player)).isZero();
    assertThat(release(zombie)).isZero();
  }

  @Test
  void blocksFromAnotherToolOrAPlayerPlacedBlockAddNothing() {
    Rockhammer hammer = learn(1);
    bench.player.holding(FakeItem.tool("diamond_shovel", 500));
    dig(5);
    bench.player.holding(pickaxe);
    PlacedBlocks placed = PlacedBlocks.install();
    try {
      BlockRef block = bench.world.set(3, 60, 3, "stone").blockAt(3, 60, 3);
      XpProvenance.recordPlacement(block, null);
      PickaxeKit.mine(bench, block);
    } finally {
      placed.uninstall();
    }

    assertThat(hammer.momentum(bench.player)).isZero();
  }

  @Test
  void withoutTheAbilityNothingIsStoredAndTheMaceIsPlain() {
    mine(20);

    assertThat(release(zombie)).isZero();
  }

  @Test
  void theReleaseRaisesTheFallBeforeTheHitSoSmashListenersSeeAFallAndItIsResetAfter() {
    learn(2);
    mine(32);

    float fall = release(zombie);
    bench.kit.hit(bench.player, zombie, 6D, false);
    bench.advance(1);

    assertThat(fall).isCloseTo(8F, within(EXACT));
    assertThat(bench.player.fallDistance()).isZero();
  }

  @Test
  void aChargedMaceGlintsOnceAtHalfAndTheReleaseHeavesWithTheLastBlock() {
    learn(1);
    List<AdaptEffectEvent> cues = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_ROCKHAMMER);
    mine(30);

    assertThat(cues).hasSize(1);
    assertThat(cues.get(0).args().integer("phase", -1)).isZero();

    release(zombie);
    bench.kit.hit(bench.player, zombie, 6D, false);

    assertThat(cues).hasSize(2);
    assertThat(cues.get(1).args().integer("phase", -1)).isEqualTo(1);
    assertThat(cues.get(1).args().number("radius", 0D)).isGreaterThan(0D);
    assertThat(cues.get(1).args().id("block", null)).isEqualTo(Id.minecraft("stone"));
  }

  private void mine(int blocks) {
    bench.player.holding(pickaxe);
    dig(blocks);
  }

  private void dig(int blocks) {
    for (int index = 0; index < blocks; index++) {
      BlockRef block = nextRock();
      PickaxeKit.mine(bench, block);
    }
  }

  private void bonus() {
    BonusBreaks.breakBlock(bench.player, nextRock(), 0);
  }

  private BlockRef nextRock() {
    int at = mined++;
    int x = 8 + at % 20;
    int y = 40 + at / 20 % 20;
    int z = 8 + at / 400;
    return bench.world.set(x, y, z, "stone").blockAt(x, y, z);
  }

  /** Swaps to the mace and attacks. */
  private float release(FakeLiving target) {
    bench.player.holding(mace);
    return attack(target);
  }

  /** Posts the pre-attack and returns the fall distance it left, which is the smash height. */
  private float attack(FakeLiving target) {
    bench.player.setFallDistance(0F);
    bench.adapt.post(new PrePlayerAttackEntityEvent(bench.player, target, true));
    return bench.player.fallDistance();
  }
}
