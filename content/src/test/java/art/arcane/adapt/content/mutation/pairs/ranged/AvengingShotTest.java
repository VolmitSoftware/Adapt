package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Golemancy, third ability: Avenging Shot hits harder on a mob that struck your golem. */
class AvengingShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;
  private GolemFixture golems;
  private RangedMob golem;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillGolemancy.class));
    archery = new Archery(bench);
    golems = new GolemFixture(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    golem = golems.golem(2.5D, 8.5D);
  }

  @AfterEach
  void stop() {
    golems.close();
    bench.close();
  }

  @Test
  void everyArrowIntoTheAttackerWithinTheWindowStrikesHarder() {
    bench.ability("ranged", "golemancy", AbilitySlot.THIRD, 1);
    strikeGolem();

    assertThat(archery.hit(archery.loose(), zombie, 10D).damage()).isCloseTo(15D, within(1.0E-9D));
    assertThat(archery.hit(archery.loose(), zombie, 10D).damage()).isCloseTo(15D, within(1.0E-9D));
  }

  @Test
  void theWindowCloses() {
    bench.ability("ranged", "golemancy", AbilitySlot.THIRD, 1);
    strikeGolem();
    bench.advance(110);

    assertThat(archery.hit(archery.loose(), zombie, 10D).damage()).isEqualTo(10D);
  }

  @Test
  void aMobThatLeftTheGolemAloneTakesTheUsualHit() {
    bench.ability("ranged", "golemancy", AbilitySlot.THIRD, 3);

    assertThat(archery.hit(archery.loose(), zombie, 10D).damage()).isEqualTo(10D);
  }

  @Test
  void theStruckGolemIsMendedByAShareOfTheDamage() {
    bench.ability("ranged", "golemancy", AbilitySlot.THIRD, 1);
    golem.setHealth(10D);
    strikeGolem();

    archery.hit(archery.loose(), zombie, 10D);

    assertThat(golem.health()).isCloseTo(13D, within(1.0E-9D));
  }

  @Test
  void aHigherLevelHitsAndMendsMore() {
    bench.ability("ranged", "golemancy", AbilitySlot.THIRD, 1);
    bench.kit.learn("ranged", "golemancy", AbilitySlot.THIRD, 3);
    golem.setHealth(5D);
    strikeGolem();

    assertThat(archery.hit(archery.loose(), zombie, 10D).damage()).isCloseTo(20D, within(1.0E-9D));
    assertThat(golem.health()).isCloseTo(13D, within(1.0E-9D));
  }

  @Test
  void aFarmedAttackerGetsNoBonusAndNoMending() {
    bench.ability("ranged", "golemancy", AbilitySlot.THIRD, 1);
    bench.adapt.post(new CreatureSpawnEvent(zombie, zombie.location(), CreatureSpawnEvent.Reason.SPAWNER));
    golem.setHealth(10D);
    strikeGolem();

    assertThat(archery.hit(archery.loose(), zombie, 10D).damage()).isEqualTo(10D);
    assertThat(golem.health()).isEqualTo(10D);
  }

  private void strikeGolem() {
    bench.adapt.post(new EntityDamageByEntityEvent(golem, zombie, zombie, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 4D,
        false, FinalDamage.IDENTITY));
  }
}
