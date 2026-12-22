package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Kinetics, second ability: Gust Batch makes more wind charges that burst wider. */
class GustBatchTest {
  private static final Id WIND_CHARGE = Id.minecraft("wind_charge");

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
  void aBreezeRodMakesExtraCharges() {
    craft.ability(AbilitySlot.SECOND, 3, GustBatch.class);

    assertThat(charges().amount()).isEqualTo(10);
  }

  @Test
  void aCraftedChargeThrowsAMobJustPastThePlainBurst() {
    craft.ability(AbilitySlot.SECOND, 3, GustBatch.class);
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 8.6D);

    burst(charges());

    assertThat(zombie.velocity().length()).isPositive();
  }

  @Test
  void aBoughtChargeAddsNoPush() {
    craft.ability(AbilitySlot.SECOND, 3, GustBatch.class);
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 8.6D);

    burst(CraftingBench.item("wind_charge", 4));

    assertThat(zombie.velocity().length()).isZero();
  }

  private ItemRef charges() {
    return craft.craft(CraftingBench.item("wind_charge", 4), WIND_CHARGE, CraftingBench.item("breeze_rod")).currentItem();
  }

  private void burst(ItemRef held) {
    craft.use(held);
    FakeProjectile charge = new FakeProjectile(WIND_CHARGE, new Loc(craft.bench.world, 0.5D, 61D, 5.5D));
    charge.setShooter(craft.bench.player);
    craft.bench.adapt.post(new ProjectileLaunchEvent(charge));
    craft.bench.adapt.post(new ProjectileHitEvent(charge, null, null, null));
  }
}
