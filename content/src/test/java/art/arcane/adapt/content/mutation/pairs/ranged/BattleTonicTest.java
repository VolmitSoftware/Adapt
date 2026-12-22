package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Brewing, third ability: Battle Tonic tops drunk potion effects back up on arrow hits. */
class BattleTonicTest {
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id REGENERATION = Id.minecraft("regeneration");
  private static final Id POTION = Id.minecraft("potion");
  private static final int LENGTH = 3600;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillBrewing.class));
    archery = new Archery(bench);
    for (Id effect : List.of(STRENGTH, SPEED, REGENERATION)) {
      bench.platform.host().potion(effect, EffectInstance.of(effect, LENGTH, 0));
      bench.platform.host().effect(effect, EffectCategory.BENEFICIAL, false);
    }
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void drink(Id effect) {
    FakeItem potion = new FakeItem(POTION, 1);
    potion.setPotionContents(PotionContents.of(effect));
    bench.adapt.post(new PlayerItemConsumeEvent(bench.player, potion, Hand.MAIN_HAND, new FakeItem(Id.minecraft("glass_bottle"), 1)));
    bench.player.addEffect(EffectInstance.of(effect, LENGTH, 0));
    bench.advance(1);
  }

  private void hit() {
    archery.hit(archery.loose(), zombie, 3D);
  }

  @Test
  void aHitAddsTimeBackToADrunkEffectAtTheFirstLevel() {
    bench.ability("ranged", "brewing", AbilitySlot.THIRD, 1);
    drink(STRENGTH);
    bench.player.setEffectDuration(STRENGTH, 1000);

    hit();

    assertThat(bench.player.effect(STRENGTH).durationTicks()).isEqualTo(1040);
  }

  @Test
  void aHigherLevelAddsMoreAndRegenerationGetsItsLostSecond() {
    bench.ability("ranged", "brewing", AbilitySlot.THIRD, 3);
    drink(STRENGTH);
    drink(REGENERATION);
    bench.player.setEffectDuration(STRENGTH, 1000);
    bench.player.setEffectDuration(REGENERATION, 1000);

    hit();

    assertThat(bench.player.effect(STRENGTH).durationTicks()).isEqualTo(1080);
    assertThat(bench.player.effect(REGENERATION).durationTicks()).isEqualTo(1100);
  }

  @Test
  void everyDrunkEffectIsToppedUpByOneHit() {
    bench.ability("ranged", "brewing", AbilitySlot.THIRD, 2);
    drink(STRENGTH);
    drink(SPEED);
    bench.player.setEffectDuration(STRENGTH, 500);
    bench.player.setEffectDuration(SPEED, 700);

    hit();

    assertThat(bench.player.effect(STRENGTH).durationTicks()).isEqualTo(560);
    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(760);
  }

  @Test
  void anEffectIsNeverToppedUpPastTheLengthItWasDrunkAt() {
    bench.ability("ranged", "brewing", AbilitySlot.THIRD, 3);
    drink(STRENGTH);
    bench.player.setEffectDuration(STRENGTH, LENGTH - 30);

    hit();

    assertThat(bench.player.effect(STRENGTH).durationTicks()).isEqualTo(LENGTH);
  }

  @Test
  void anEffectThatWasNotDrunkIsNotToppedUp() {
    bench.ability("ranged", "brewing", AbilitySlot.THIRD, 3);
    drink(STRENGTH);
    bench.player.addEffect(EffectInstance.of(SPEED, 400, 0).withAmbient(true));

    hit();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(400);
  }

  @Test
  void aDrinkOfAnotherTypeLeavesABeaconEffectAlone() {
    bench.ability("ranged", "brewing", AbilitySlot.THIRD, 3);
    drink(STRENGTH);
    bench.player.addEffect(EffectInstance.of(SPEED, 400, 0));

    hit();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(400);
  }

  @Test
  void aHitOnAFarmedMobAddsNothing() {
    bench.ability("ranged", "brewing", AbilitySlot.THIRD, 3);
    drink(STRENGTH);
    bench.player.setEffectDuration(STRENGTH, 1000);
    bench.adapt.post(new CreatureSpawnEvent(zombie, zombie.location(), CreatureSpawnEvent.Reason.SPAWNER));

    hit();

    assertThat(bench.player.effect(STRENGTH).durationTicks()).isEqualTo(1000);
  }

  @Test
  void aHitOnAPassiveMobAddsNothing() {
    bench.ability("ranged", "brewing", AbilitySlot.THIRD, 3);
    drink(STRENGTH);
    bench.player.setEffectDuration(STRENGTH, 1000);
    FakeLiving cow = bench.world.add(new FakeLiving(Id.minecraft("cow"), zombie.location()));

    archery.hit(archery.loose(), cow, 3D);

    assertThat(bench.player.effect(STRENGTH).durationTicks()).isEqualTo(1000);
  }
}
