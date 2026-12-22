package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Kinetics, first ability: Rolling Workshop gives back speed when a Portable Table closes. */
class RollingWorkshopTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillKinetics.class, "kinetics");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void closingGivesBackEightyPercentAtTheFirstLevel() {
    craft.ability(AbilitySlot.FIRST, 1, RollingWorkshop.class);

    assertThat(speedAfterCraftingOnTheMove()).isCloseTo(0.8D, within(1.0E-9D));
  }

  @Test
  void theTopLevelGivesItAllBack() {
    craft.ability(AbilitySlot.FIRST, 3, RollingWorkshop.class);

    assertThat(speedAfterCraftingOnTheMove()).isCloseTo(1D, within(1.0E-9D));
  }

  @Test
  void aTableOpenedOnADeniedBlockStillGivesTheSpeedBack() {
    craft.ability(AbilitySlot.FIRST, 3, RollingWorkshop.class);
    walk();
    PortableBench.openOnDeniedBlock(craft);
    craft.bench.player.setVelocity(Vec3.ZERO);
    PortableBench.close(craft);

    assertThat(craft.bench.player.velocity().length()).isCloseTo(1D, within(1.0E-9D));
  }

  @Test
  void standingStillGivesNothing() {
    craft.ability(AbilitySlot.FIRST, 3, RollingWorkshop.class);
    craft.bench.player.setVelocity(Vec3.ZERO);
    PortableBench.open(craft);
    PortableBench.close(craft);

    assertThat(craft.bench.player.velocity().length()).isZero();
  }

  @Test
  void aRefusedTableKeepsNoSpeed() {
    craft.ability(AbilitySlot.FIRST, 3, RollingWorkshop.class);
    walk();
    PortableBench.refused(craft);
    craft.bench.player.setVelocity(Vec3.ZERO);
    PortableBench.close(craft);

    assertThat(craft.bench.player.velocity().length()).isZero();
  }

  @Test
  void theWalkersStrideIsGivenBackThoughTheServerHoldsNoWalkingVelocityAndThisTickBroughtNoMove() {
    craft.ability(AbilitySlot.FIRST, 1, RollingWorkshop.class);
    craft.bench.player.setVelocity(Vec3.ZERO);
    walk();
    craft.bench.player.setMovement(Vec3.ZERO);
    PortableBench.open(craft);
    PortableBench.close(craft);

    assertThat(craft.bench.player.velocity().length()).isCloseTo(0.8D, within(1.0E-9D));
  }

  /** A one-block step forward, which the server velocity of a walking player never holds. */
  private void walk() {
    Loc here = craft.bench.player.location();
    craft.bench.adapt.post(new PlayerMoveEvent(craft.bench.player, here, here.add(0D, 0D, 1D)));
  }

  private double speedAfterCraftingOnTheMove() {
    walk();
    PortableBench.open(craft);
    craft.bench.player.setVelocity(Vec3.ZERO);
    PortableBench.close(craft);
    return craft.bench.player.velocity().length();
  }
}
