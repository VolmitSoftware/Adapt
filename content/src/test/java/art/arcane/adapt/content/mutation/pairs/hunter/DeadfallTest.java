package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Hunter leading Axes, first ability: Deadfall drops a felled trunk on the creatures ahead. */
class DeadfallTest {
  private static final int TREE_X = 0;
  private static final int TREE_Z = 2;
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private HunterBench hunter;
  private ApexPredator apex;
  private List<AdaptEffectEvent> cues;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "axes", SkillAxes.class);
    hunter.bench.player.holding(FakeItem.tool("iron_axe", 250));
    for (int x = -12; x <= 12; x++) {
      for (int z = -4; z <= 16; z++) {
        hunter.bench.world.set(x, SignatureBench.Y - 1, z, "dirt");
      }
    }
    cues = hunter.cues(HunterPairCues.DEADFALL);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  private void learn(int level) {
    hunter.learn(AbilitySlot.FIRST, level);
    hunter.bench.upgrade("axes", Timberfall.class, 1);
    apex = hunter.bench.upgrade("hunter", ApexPredator.class, 1);
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
  }

  /** Fells a six-log oak in front of the player with a sneaking Timberfall swing and lets the trunk land. */
  private void fell(boolean placed) {
    hunter.bench.player.setSneaking(true);
    for (int y = SignatureBench.Y; y < SignatureBench.Y + 6; y++) {
      hunter.bench.world.set(TREE_X, y, TREE_Z, "oak_log");
    }
    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(placed);
      hunter.bench.breakBlock(hunter.bench.world.blockAt(TREE_X, SignatureBench.Y, TREE_Z));
      hunter.bench.world.set(TREE_X, SignatureBench.Y, TREE_Z, "air");
      hunter.bench.advance(40);
    }
  }

  private int stacks(HunterMob mob) {
    return apex.ramps.stacks(hunter.bench.player.uuid(), mob.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
  }

  @Test
  void aFellingWithAHostileAheadDropsTheTrunkOnIt() {
    learn(1);
    HunterMob zombie = hunter.zombie(0.5D, 6.5D);

    fell(false);

    assertThat(zombie.damageTaken()).isCloseTo(6D, within(1.0E-9D));
    assertThat(Roots.rooted(zombie)).isTrue();
    assertThat(stacks(zombie)).isEqualTo(2);
    assertThat(HunterKit.trailed(hunter.bench.player, zombie)).isTrue();
    assertThat(cues).hasSize(2);
  }

  @Test
  void theLevelRaisesDamageAndStacks() {
    learn(3);
    HunterMob zombie = hunter.zombie(0.5D, 6.5D);

    fell(false);

    assertThat(zombie.damageTaken()).isCloseTo(12D, within(1.0E-9D));
    assertThat(stacks(zombie)).isEqualTo(4);
    Deadfall deadfall = hunter.bench.handler("hunter", "axes", AbilitySlot.FIRST, Deadfall.class);
    assertThat(deadfall.cooldownMillis(1)).isEqualTo(20_000L);
    assertThat(deadfall.cooldownMillis(3)).isEqualTo(12_000L);
  }

  @Test
  void aHostileOutsideTheConeDropsNothing() {
    learn(3);
    HunterMob zombie = hunter.zombie(7.5D, 2.5D);

    fell(false);

    assertThat(zombie.damageTaken()).isZero();
    assertThat(cues).isEmpty();
  }

  @Test
  void aTowerOfPlacedLogsNeverFalls() {
    learn(3);
    HunterMob zombie = hunter.zombie(0.5D, 6.5D);

    fell(true);

    assertThat(zombie.damageTaken()).isZero();
    assertThat(Roots.rooted(zombie)).isFalse();
  }

  @Test
  void bigGameTakesTheMultiplier() {
    learn(1);
    HunterMob ravager = hunter.mob("ravager", 0.5D, 6.5D, EntityTrait.MONSTER, EntityTrait.ENEMY);

    fell(false);

    assertThat(ravager.damageTaken()).isCloseTo(9D, within(1.0E-9D));
    assertThat(Roots.rooted(ravager)).isTrue();
  }

  @Test
  void aBossIsHurtButNeverPinned() {
    learn(1);
    HunterMob warden = hunter.mob("warden", 0.5D, 6.5D, EntityTrait.MONSTER, EntityTrait.ENEMY);

    fell(false);

    assertThat(warden.damageTaken()).isGreaterThan(0D);
    assertThat(Roots.rooted(warden)).isFalse();
  }

  @Test
  void aPlayerUnderTheTrunkTakesHalfAndIsSlowedNotPinned() {
    learn(1);
    hunter.zombie(0.5D, 7.5D);
    FakePlayer rival = hunter.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 5.5D);

    fell(false);

    assertThat(rival.damageTaken()).isCloseTo(3D, within(1.0E-9D));
    assertThat(rival.hasEffect(SLOWNESS)).isTrue();
    assertThat(rival.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(Roots.rooted(rival)).isFalse();
  }

  @Test
  void atMostEightCreaturesAreStruck() {
    learn(3);
    List<HunterMob> pack = new ArrayList<>();
    for (int i = 0; i < 10; i++) {
      pack.add(hunter.zombie(i % 2 == 0 ? 0.2D : 0.8D, 3.5D + (i * 0.5D)));
    }

    fell(false);

    assertThat(pack.stream().filter((HunterMob mob) -> mob.damageTaken() > 0D).count()).isEqualTo(8L);
  }

  @Test
  void aSecondFellingInsideTheCooldownDropsNothing() {
    learn(1);
    hunter.zombie(0.5D, 6.5D);
    fell(false);
    HunterMob second = hunter.zombie(0.5D, 5.5D);

    fell(false);

    assertThat(second.damageTaken()).isZero();
  }

  @Test
  void theFallPlacesNoBlockAndLeavesTheDropsToTimberfall() {
    learn(1);
    hunter.zombie(0.5D, 6.5D);
    int before = hunter.count("oak_log");

    fell(false);

    for (int z = TREE_Z + 1; z <= TREE_Z + 6; z++) {
      assertThat(hunter.bench.world.blockAt(TREE_X, SignatureBench.Y, z).isAir()).isTrue();
    }
    assertThat(hunter.count("oak_log") - before).as("the five logs above the cut, once each").isEqualTo(5);
  }

  @Test
  void petsNamedMobsAndOtherPlayersAnimalsAreSkipped() {
    learn(1);
    hunter.zombie(0.5D, 8.5D);
    HunterMob pet = hunter.pet(0.5D, 4.5D);
    HunterMob named = hunter.zombie(0.5D, 5.5D);
    named.setCustomName("Bob", true);
    HunterMob foreign = hunter.mob("wolf", 0.5D, 6.5D, EntityTrait.ANIMAL, EntityTrait.TAMEABLE);
    foreign.setTameOwner(UUID.randomUUID());

    fell(false);

    assertThat(pet.damageTaken()).isZero();
    assertThat(named.damageTaken()).isZero();
    assertThat(foreign.damageTaken()).isZero();
  }
}
