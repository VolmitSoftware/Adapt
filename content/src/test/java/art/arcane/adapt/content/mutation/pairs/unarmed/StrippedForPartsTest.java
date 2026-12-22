package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.SeismicThrow;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.value.Vec3;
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

/** Unarmed leading Crafting, second ability: Stripped for Parts rips a thrown or finished mob's gear into shrapnel. */
class StrippedForPartsTest {
  /** An iron chestplate (4) and a diamond sword (6). */
  private static final double SHRAPNEL = 10D;
  private static final Vec3 FORWARD = new Vec3(0D, 0D, 0.6D);

  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private UnarmedCueSpy cues;
  private FakeLiving zombie;
  private FakeLiving near;
  private ScrapTemper temper;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillCrafting.class));
    moves = new UnarmedMoves(bench);
    cues = new UnarmedCueSpy();
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    zombie.setEquipment(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("diamond_sword"));
    near = standing(0.5D, 5D);
  }

  @AfterEach
  void stop() {
    cues.close();
    moves.close();
    bench.close();
  }

  private FakeLiving standing(double x, double z) {
    FakeLiving other = MutationKit.zombie(bench.world, x, SignatureBench.Y, z);
    other.setOnGround(true);
    return other;
  }

  private StrippedForParts learn(int level) {
    bench.ability("unarmed", "crafting", AbilitySlot.SECOND, level);
    bench.upgrade("unarmed", SeismicThrow.class, 3);
    bench.kit.learn("unarmed", "crafting", AbilitySlot.FIRST, level);
    temper = bench.handler("unarmed", "crafting", AbilitySlot.FIRST, ScrapTemper.class);
    return bench.handler("unarmed", "crafting", AbilitySlot.SECOND, StrippedForParts.class);
  }

  private void throwAndLand() {
    moves.hurl(zombie);
    moves.fly(zombie, FORWARD.withY(0.4D), false);
    moves.fly(zombie, FORWARD.withY(-0.2D), true);
  }

  @Test
  void aFinisherRipsOffTheGearAndHurtsTheCrowdByTier() {
    learn(1);

    moves.finish(zombie, 1);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).isEmpty()).isTrue();
    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).isEmpty()).isTrue();
    assertThat(zombie.equipmentDropChance(EquipmentSlot.CHEST)).isZero();
    assertThat(near.damageTaken()).isCloseTo(SHRAPNEL, within(1.0E-9D));
    assertThat(cues.sent("stripped_for_parts")).isTrue();
  }

  @Test
  void aThrownMobLosesItsGearWhereItLands() {
    learn(1);

    throwAndLand();

    assertThat(zombie.equipment(EquipmentSlot.CHEST).isEmpty()).isTrue();
    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).isEmpty()).isTrue();
    assertThat(near.damageTaken()).isGreaterThanOrEqualTo(SHRAPNEL);
    assertThat(cues.sent("stripped_for_parts")).isTrue();
  }

  @Test
  void nothingIsStrippedBeforeTheLanding() {
    learn(1);

    moves.hurl(zombie);
    moves.fly(zombie, FORWARD.withY(0.4D), false);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).isEmpty()).isFalse();
    assertThat(cues.sent("stripped_for_parts")).isFalse();
  }

  @Test
  void theFirstLevelRadiusStopsShortOfTheEdge() {
    FakeLiving edge = standing(0.5D, 6D);
    learn(1);

    moves.finish(zombie, 1);

    assertThat(edge.damageTaken()).isZero();
    assertThat(near.damageTaken()).isPositive();
  }

  @Test
  void theSecondLevelRadiusReachesTheEdge() {
    FakeLiving edge = standing(0.5D, 6D);
    learn(2);

    moves.finish(zombie, 1);

    assertThat(edge.damageTaken()).isCloseTo(SHRAPNEL, within(1.0E-9D));
  }

  @Test
  void aNaturalMobFeedsHalfItsScrapAtLevelOne() {
    learn(1);

    moves.finish(zombie, 1);

    assertThat(temper.held(bench.player)).isEqualTo(5);
  }

  @Test
  void aNaturalMobFeedsAllItsScrapAtLevelTwo() {
    learn(2);

    moves.finish(zombie, 1);

    assertThat(temper.held(bench.player)).isEqualTo(10);
  }

  @Test
  void aFarmedMobGivesShrapnelButNoTemper() {
    learn(1);
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);

    moves.finish(zombie, 1);

    assertThat(near.damageTaken()).isCloseTo(SHRAPNEL, within(1.0E-9D));
    assertThat(temper.held(bench.player)).isZero();
  }

  @Test
  void withoutScrapTemperTheScrapGivesNothing() {
    bench.ability("unarmed", "crafting", AbilitySlot.SECOND, 1);
    bench.upgrade("unarmed", SeismicThrow.class, 3);
    ScrapTemper unlearned = bench.handler("unarmed", "crafting", AbilitySlot.FIRST, ScrapTemper.class);

    moves.finish(zombie, 1);

    assertThat(unlearned.held(bench.player)).isZero();
    assertThat(near.damageTaken()).isCloseTo(SHRAPNEL, within(1.0E-9D));
  }

  @Test
  void noItemsDropAndPlayersKeepTheirGear() {
    learn(1);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);
    rival.setOnGround(true);
    rival.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));

    moves.finish(zombie, 1);
    moves.finish(rival, 1);

    assertThat(bench.world.items()).isEmpty();
    assertThat(rival.inventory().armor(EquipmentSlot.CHEST).isEmpty()).isFalse();
  }

  @Test
  void aMobWithNoGearFiresNothing() {
    learn(1);
    zombie.setEquipment(EquipmentSlot.CHEST, FakeItem.empty());
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.empty());

    moves.finish(zombie, 1);

    assertThat(near.damageTaken()).isZero();
    assertThat(cues.sent("stripped_for_parts")).isFalse();
  }

  @Test
  void yourOwnPetKeepsItsGear() {
    learn(1);
    zombie.setTameOwner(bench.player.uuid());

    moves.finish(zombie, 1);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).isEmpty()).isFalse();
    assertThat(near.damageTaken()).isZero();
  }
}
