package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Ranged, third ability: Masterwork Bowstring makes part draws count for more. */
class MasterworkBowstringTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillRanged.class, "ranged");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aHalfDrawFromAMasterworkBowFliesFifteenPercentFaster() {
    craft.ability(AbilitySlot.THIRD, 1, MasterworkBowstring.class);

    assertThat(shoot(Forging.mark(FakeItem.tool("bow", 384), 40), 0.5F)).isCloseTo(1.15D, within(1.0E-6D));
  }

  @Test
  void theTopLevelDrawsThirtyFivePercentFurtherButNeverPastFull() {
    craft.ability(AbilitySlot.THIRD, 3, MasterworkBowstring.class);

    assertThat(shoot(Forging.mark(FakeItem.tool("bow", 384), 40), 0.5F)).isCloseTo(1.35D, within(1.0E-6D));
    assertThat(shoot(Forging.mark(FakeItem.tool("bow", 384), 40), 0.9F)).isCloseTo(1D / 0.9D, within(1.0E-6D));
  }

  @Test
  void aPlainBowShootsAsUsual() {
    craft.ability(AbilitySlot.THIRD, 3, MasterworkBowstring.class);

    assertThat(shoot(FakeItem.tool("bow", 384), 0.5F)).isCloseTo(1D, within(1.0E-6D));
  }

  @Test
  void aBoostedShotSnapsTheStringWithoutTheAnvil() {
    craft.ability(AbilitySlot.THIRD, 1, MasterworkBowstring.class);

    shoot(Forging.mark(FakeItem.tool("bow", 384), 40), 0.5F);

    assertThat(craft.bench.player.heardSounds()).contains(Id.minecraft("entity.arrow.shoot"))
        .doesNotContain(Id.minecraft("block.anvil.hit"), Id.minecraft("entity.item.pickup"));
  }

  private double shoot(ItemRef bow, float force) {
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), new Loc(craft.bench.world, 0.5D, 62D, 0.5D));
    arrow.setVelocity(new Vec3(0D, 0D, 1D));
    craft.bench.adapt.post(new EntityShootBowEvent(craft.bench.player, bow, CraftingBench.item("arrow"), arrow,
        Hand.MAIN_HAND, force, true));
    return arrow.velocity().length();
  }
}
