package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Excavation, third ability: Mudslide flings the ground under you at the attacker of every parry. */
class MudslideTest {
  private static final int Y = SignatureBench.Y;
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id BLINDNESS = Id.minecraft("blindness");

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "excavation", SkillExcavation.class);
    ground("dirt");
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aParryOnSoftGroundHurtsBlindsSlowsAndShovesTheAttacker() {
    shield.ability(AbilitySlot.THIRD, 1, Mudslide.class);
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);

    shield.parry(zombie);
    shield.bench.advance(20);

    assertThat(20D - zombie.health()).isCloseTo(4D, within(1.0E-6D));
    assertThat(zombie.hasEffect(BLINDNESS)).isTrue();
    assertThat(zombie.effect(BLINDNESS).durationTicks()).isLessThanOrEqualTo(20);
    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(zombie.velocity().z()).isGreaterThan(0.2D);
  }

  @Test
  void aParryOnStoneFiresToo() {
    shield.ability(AbilitySlot.THIRD, 1, Mudslide.class);
    ground("stone");
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);

    shield.parry(zombie);
    shield.bench.advance(20);

    assertThat(20D - zombie.health()).isCloseTo(4D, within(1.0E-6D));
  }

  @Test
  void theTopLevelHitsHarder() {
    shield.ability(AbilitySlot.THIRD, 3, Mudslide.class);
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);

    shield.parry(zombie);
    shield.bench.advance(20);

    assertThat(20D - zombie.health()).isCloseTo(8D, within(1.0E-6D));
  }

  @Test
  void everyParryFiresWithNoCooldownOfItsOwn() {
    Mudslide mud = shield.ability(AbilitySlot.THIRD, 1, Mudslide.class);
    FakeLiving first = shield.zombie(0.5D, 2.5D);
    FakeLiving second = shield.zombie(1.5D, 2.5D);

    shield.parry(first);
    shield.bench.advance(20);
    shield.parry(second);
    shield.bench.advance(20);

    assertThat(first.health()).isLessThan(20D);
    assertThat(second.health()).isLessThan(20D);
    assertThat(shield.bench.ready(mud)).isTrue();
  }

  @Test
  void aPlayerAttackerIsBlindedBrieflyAndNotSlowed() {
    shield.ability(AbilitySlot.THIRD, 1, Mudslide.class);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, Y, 2.5D);

    shield.parry(rival);
    shield.bench.advance(20);

    assertThat(rival.health()).isLessThan(rival.maxHealth());
    assertThat(rival.hasEffect(BLINDNESS)).isTrue();
    assertThat(rival.effect(BLINDNESS).durationTicks()).isLessThanOrEqualTo(10);
    assertThat(rival.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aParryWithNoGroundUnderYouDoesNothing() {
    shield.ability(AbilitySlot.THIRD, 1, Mudslide.class);
    ground("air");
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);

    shield.parry(zombie);
    shield.bench.advance(20);

    assertThat(zombie.health()).isEqualTo(20D);
    assertThat(zombie.hasEffect(BLINDNESS)).isFalse();
  }

  private void ground(String type) {
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 6; z++) {
        shield.bench.world.set(x, Y - 1, z, type);
      }
    }
  }
}
