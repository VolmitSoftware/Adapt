package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.Burial;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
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

/** Blocking leading Pickaxe, second ability: Ceiling Debt drops the cave ceiling on a parried attacker. */
class CeilingDebtTest {
  private static final int Y = SignatureBench.Y;
  private static final int CEILING = Y + 3;
  private static final Id STONE = Id.minecraft("stone");
  private static final Id AIR = Id.minecraft("air");

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "pickaxe", SkillPickaxes.class);
    for (int x = -4; x <= 5; x++) {
      for (int z = -3; z <= 7; z++) {
        shield.bench.world.set(x, Y - 1, z, "stone");
        shield.bench.world.set(x, CEILING, z, "stone");
        shield.bench.world.set(x, CEILING + 1, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aParryUnderPlainStoneDropsTheSlabBuriesTheMobAndPutsTheStoneBack() {
    shield.ability(AbilitySlot.SECOND, 1, CeilingDebt.class);
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);

    shield.parry(zombie);
    shield.bench.advance(1);

    assertThat(20D - zombie.health()).isCloseTo(4D, within(1.0E-6D));
    assertThat(Burial.buried(zombie)).isTrue();
    assertThat(type(0, 2)).isEqualTo(AIR);
    assertThat(type(1, 3)).isEqualTo(AIR);
    assertThat(type(2, 2)).isEqualTo(STONE);

    shield.bench.advance(45);

    assertThat(type(0, 2)).isEqualTo(STONE);
    assertThat(type(1, 3)).isEqualTo(STONE);
  }

  @Test
  void theTopLevelDropsAWiderHeavierSlab() {
    shield.ability(AbilitySlot.SECOND, 3, CeilingDebt.class);
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);

    shield.parry(zombie);
    shield.bench.advance(1);

    assertThat(20D - zombie.health()).isCloseTo(8D, within(1.0E-6D));
    assertThat(type(-1, 1)).isEqualTo(AIR);
    assertThat(type(1, 3)).isEqualTo(AIR);
  }

  @Test
  void waterAboveTheSlabRefusesTheCaveIn() {
    shield.ability(AbilitySlot.SECOND, 1, CeilingDebt.class);
    shield.bench.world.set(1, CEILING + 1, 3, "water");
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);

    shield.parry(zombie);
    shield.bench.advance(1);

    assertThat(zombie.health()).isEqualTo(20D);
    assertThat(type(0, 2)).isEqualTo(STONE);
  }

  @Test
  void gravelBesideTheSlabRefusesTheCaveIn() {
    shield.ability(AbilitySlot.SECOND, 1, CeilingDebt.class);
    shield.bench.world.set(-1, CEILING, 2, "gravel");
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);

    shield.parry(zombie);
    shield.bench.advance(1);

    assertThat(zombie.health()).isEqualTo(20D);
    assertThat(type(0, 2)).isEqualTo(STONE);
  }

  @Test
  void oresStayInTheCeiling() {
    shield.ability(AbilitySlot.SECOND, 1, CeilingDebt.class);
    shield.bench.world.set(1, CEILING, 3, "iron_ore");
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);

    shield.parry(zombie);
    shield.bench.advance(1);

    assertThat(type(0, 2)).isEqualTo(AIR);
    assertThat(type(1, 3)).isEqualTo(Id.minecraft("iron_ore"));
  }

  @Test
  void aPlayerInTheSlabSpotAtRestoreIsLoweredUnhurt() {
    shield.ability(AbilitySlot.SECOND, 1, CeilingDebt.class);
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);
    shield.parry(zombie);
    shield.bench.advance(1);
    FakePlayer climber = shield.bench.platform.player("Climber", 1.5D, CEILING, 3.5D);
    double health = climber.health();

    shield.bench.advance(45);

    assertThat(type(1, 3)).isEqualTo(STONE);
    assertThat(climber.location().y()).isLessThan(CEILING);
    assertThat(climber.health()).isEqualTo(health);
  }

  @Test
  void aRestartPutsAPendingSlabBack() {
    shield.ability(AbilitySlot.SECOND, 1, CeilingDebt.class);
    shield.parry(shield.zombie(0.5D, 2.5D));
    shield.bench.advance(1);
    assertThat(type(0, 2)).isEqualTo(AIR);

    shield.bench.restart();
    shield.bench.advance(1);

    assertThat(type(0, 2)).isEqualTo(STONE);
  }

  @Test
  void aPlayerAttackerIsHurtButNotBuriedAndTheCooldownHoldsTheNextParry() {
    CeilingDebt debt = shield.ability(AbilitySlot.SECOND, 1, CeilingDebt.class);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, Y, 2.5D);
    double health = rival.health();

    shield.parry(rival);
    shield.bench.advance(1);

    assertThat(health - rival.health()).isCloseTo(4D, within(1.0E-6D));
    assertThat(Burial.buried(rival)).isFalse();
    assertThat(shield.bench.ready(debt)).isFalse();
    FakeLiving zombie = shield.zombie(1.5D, 2.5D);
    shield.parry(zombie);
    shield.bench.advance(1);
    assertThat(zombie.health()).isEqualTo(20D);
  }

  private Id type(int x, int z) {
    return shield.bench.world.blockAt(x, CEILING, z).type();
  }
}
