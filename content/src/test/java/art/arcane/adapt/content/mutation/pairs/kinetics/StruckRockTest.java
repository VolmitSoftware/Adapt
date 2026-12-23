package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Kinetics leading Pickaxe, third ability: Struck Rock. */
class StruckRockTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private KineticsBench k;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "pickaxe", SkillPickaxes.class);
    zombie = k.zombie(0.5D, 2D);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void eachNaturalBlockMinedStoresOneBlockOfSmashHeightForTheNextMaceHit() {
    k.learn(AbilitySlot.THIRD, 1, StruckRock.class);

    mine(4);
    k.holdMace();

    assertThat(preAttack()).isCloseTo(4F, within(1.0E-6F));
  }

  @Test
  void theMaceHitScoresAsASmashFromTheStoredHeightAndTheFallIsPutBack() {
    k.learn(AbilitySlot.THIRD, 1, StruckRock.class);
    mine(3);
    k.holdMace();

    preAttack();
    EntityDamageByEntityEvent hit = k.bench.kit.hit(k.bench.player, zombie, 6D, false);
    k.bench.advance(1);

    assertThat(k.bench.player.fallDistance()).isZero();
    assertThat(hit).isNotNull();
  }

  @Test
  void withoutAPreAttackTheHitGetsTheMissingSmash() {
    k.learn(AbilitySlot.THIRD, 1, StruckRock.class);
    mine(5);
    k.holdMace();

    EntityDamageByEntityEvent hit = k.bench.kit.hit(k.bench.player, zombie, 6D, false);

    assertThat(hit.damage()).isCloseTo(6D + MaceSmash.bonus(5D, 0), within(1.0E-6D));
  }

  @Test
  void storedHeightStopsAtTheLevelCap() {
    k.learn(AbilitySlot.THIRD, 1, StruckRock.class);
    mine(10);
    k.holdMace();

    assertThat(preAttack()).isCloseTo(6F, within(1.0E-6F));
  }

  @Test
  void theTopLevelHoldsTwelveBlocks() {
    k.learn(AbilitySlot.THIRD, 3, StruckRock.class);
    mine(15);
    k.holdMace();

    assertThat(preAttack()).isCloseTo(12F, within(1.0E-6F));
  }

  @Test
  void oneHitSpendsItAll() {
    k.learn(AbilitySlot.THIRD, 1, StruckRock.class);
    mine(4);
    k.holdMace();
    preAttack();
    k.bench.kit.hit(k.bench.player, zombie, 6D, false);
    k.bench.advance(1);

    assertThat(preAttack()).isZero();
  }

  @Test
  void weightLapsesThirtySecondsAfterTheLastBlock() {
    k.learn(AbilitySlot.THIRD, 1, StruckRock.class);
    mine(4);
    k.holdMace();
    k.bench.advance(601);

    assertThat(preAttack()).isZero();
  }

  @Test
  void aBlockMinedLaterRestartsTheHold() {
    k.learn(AbilitySlot.THIRD, 1, StruckRock.class);
    mine(2);
    k.bench.advance(500);
    mine(1);
    k.bench.advance(500);
    k.holdMace();

    assertThat(preAttack()).isCloseTo(3F, within(1.0E-6F));
  }

  @Test
  void placedBlocksStoreNothing() {
    k.learn(AbilitySlot.THIRD, 1, StruckRock.class);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      mine(4);
    }
    k.holdMace();

    assertThat(preAttack()).isZero();
  }

  @Test
  void aSpearHitDoesNotSpendIt() {
    k.learn(AbilitySlot.THIRD, 1, StruckRock.class);
    mine(4);
    k.holdSpear();

    assertThat(preAttack()).isZero();
    k.holdMace();
    assertThat(preAttack()).isCloseTo(4F, within(1.0E-6F));
  }

  private void mine(int blocks) {
    k.bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    for (int i = 0; i < blocks; i++) {
      k.bench.world.set(0, Y, 5 + i, "stone");
      k.bench.breakBlock(k.bench.world.blockAt(0, Y, 5 + i));
    }
  }

  /** Posts the pre-attack and returns the fall distance it left on the player. */
  private float preAttack() {
    k.bench.player.setFallDistance(0F);
    k.bench.adapt.post(new PrePlayerAttackEntityEvent(k.bench.player, zombie, true));
    return k.bench.player.fallDistance();
  }
}
