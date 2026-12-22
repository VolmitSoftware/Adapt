package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EffectInstance;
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

/** Blocking leading Nether, second ability: Infernal Bash bursts every landed bash into hellfire around the target. */
class InfernalBashTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "nether", SkillNether.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBashBurnsAndHurtsTheTargetAndEverythingWithinFourBlocks() {
    shield.ability(AbilitySlot.SECOND, 1, InfernalBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    FakeLiving near = shield.zombie(3.5D, 2D);
    FakeLiving far = shield.zombie(6.5D, 2D);

    shield.bash(target, 4D);
    shield.bench.advance(2);

    for (FakeLiving hit : new FakeLiving[] {target, near}) {
      assertThat(20D - hit.health()).isCloseTo(4D, within(1.0E-6D));
      assertThat(hit.fireTicks()).isEqualTo(100);
    }
    assertThat(far.health()).isCloseTo(20D, within(1.0E-6D));
    assertThat(far.fireTicks()).isZero();
  }

  @Test
  void theTopLevelHurtsAndBurnsMore() {
    shield.ability(AbilitySlot.SECOND, 3, InfernalBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    FakeLiving near = shield.zombie(1.5D, 2D);

    shield.bash(target, 4D);
    shield.bench.advance(2);

    assertThat(20D - near.health()).isCloseTo(8D, within(1.0E-6D));
    assertThat(near.fireTicks()).isEqualTo(180);
  }

  @Test
  void theBashedTargetIsThrownBackEvenWhenItCannotBurn() {
    shield.ability(AbilitySlot.SECOND, 1, InfernalBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    target.setFireImmune(true);

    shield.bash(target, 4D);
    shield.bench.advance(2);

    assertThat(target.velocity().z()).isGreaterThan(0.5D);
    assertThat(target.health()).isCloseTo(20D, within(1.0E-6D));
    assertThat(target.fireTicks()).isZero();
  }

  @Test
  void aFireResistantCreatureInTheBurstTakesNothing() {
    shield.ability(AbilitySlot.SECOND, 1, InfernalBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    FakeLiving warded = shield.zombie(1.5D, 2D);
    warded.addEffect(EffectInstance.of(Id.minecraft("fire_resistance"), 600, 0));

    shield.bash(target, 4D);
    shield.bench.advance(2);

    assertThat(warded.health()).isCloseTo(20D, within(1.0E-6D));
    assertThat(warded.fireTicks()).isZero();
  }

  @Test
  void aPlayerInTheBurstTakesHalfAndBurnsTwoSeconds() {
    shield.ability(AbilitySlot.SECOND, 1, InfernalBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    FakePlayer rival = shield.bench.platform.player("Rival", 1.5D, SignatureBench.Y, 2D);

    shield.bash(target, 4D);
    shield.bench.advance(2);

    assertThat(rival.maxHealth() - rival.health()).isCloseTo(2D, within(1.0E-6D));
    assertThat(rival.fireTicks()).isEqualTo(40);
  }

  @Test
  void noFireBlocksAreLeftBehind() {
    shield.ability(AbilitySlot.SECOND, 3, InfernalBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);

    shield.bash(target, 4D);
    shield.bench.advance(40);

    for (int x = -4; x <= 5; x++) {
      for (int z = -2; z <= 6; z++) {
        for (int y = 0; y <= 2; y++) {
          assertThat(shield.bench.world.blockAt(x, (int) SignatureBench.Y + y, z).type()).isNotEqualTo(Id.minecraft("fire"));
        }
      }
    }
  }

  @Test
  void aPlainHitThatIsNotABashBurstsNothing() {
    shield.ability(AbilitySlot.SECOND, 3, InfernalBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    FakeLiving near = shield.zombie(1.5D, 2D);

    shield.bench.kit.hit(shield.bench.player, target, 4D, false);
    shield.bench.advance(2);

    assertThat(near.health()).isCloseTo(20D, within(1.0E-6D));
    assertThat(near.fireTicks()).isZero();
  }
}
