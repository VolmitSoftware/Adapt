package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Enchanting, second ability: Drowned Siphon makes drowned give up their tridents. */
class DrownedSiphonTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillEnchanting.class, "enchanting");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aDrownedKilledByAThrownTridentDropsItsEnchantedTrident() {
    DrownedSiphon ability = sea.ability(AbilitySlot.SECOND, 1, DrownedSiphon.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    FakeLiving drowned = drowned();

    EntityDeathEvent death = sea.bench.adapt.post(new EntityDeathEvent(drowned, sea.bench.player, sea.throwTrident(),
        sea.bench.player, DamageCause.PROJECTILE, List.of(), 0));

    assertThat(death.drops()).anyMatch((ItemRef drop) -> drop.type().equals(Id.minecraft("trident"))
        && drop.enchantmentLevel(Id.minecraft("loyalty")) == 2);
  }

  @Test
  void aWornTridentComesBackNoLessWorn() {
    DrownedSiphon ability = sea.ability(AbilitySlot.SECOND, 3, DrownedSiphon.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    FakeLiving drowned = drowned();
    drowned.equipment(EquipmentSlot.MAIN_HAND).setDamage(240);

    EntityDeathEvent death = sea.bench.adapt.post(new EntityDeathEvent(drowned, sea.bench.player, sea.throwTrident(),
        sea.bench.player, DamageCause.PROJECTILE, List.of(), 0));

    assertThat(death.drops()).filteredOn((ItemRef drop) -> drop.type().equals(Id.minecraft("trident")))
        .singleElement().extracting(ItemRef::damage).isEqualTo(240);
  }

  @Test
  void aDrownedKilledWithASwordDropsNothing() {
    DrownedSiphon ability = sea.ability(AbilitySlot.SECOND, 3, DrownedSiphon.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    sea.bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250));

    EntityDeathEvent death = sea.bench.adapt.post(new EntityDeathEvent(drowned(), sea.bench.player, sea.bench.player,
        sea.bench.player, DamageCause.ENTITY_ATTACK, List.of(), 0));

    assertThat(death.drops()).noneMatch((ItemRef drop) -> drop.type().equals(Id.minecraft("trident")));
  }

  @Test
  void theRunesLeaveTheDrownedsHandANextTick() {
    DrownedSiphon ability = sea.ability(AbilitySlot.SECOND, 1, DrownedSiphon.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    FakeLiving drowned = drowned();

    try (SeaborneCueSpy spy = new SeaborneCueSpy()) {
      sea.bench.adapt.post(new EntityDeathEvent(drowned, sea.bench.player, sea.throwTrident(), sea.bench.player,
          DamageCause.PROJECTILE, List.of(), 0));

      assertThat(spy.named("drowned_siphon")).isEmpty();

      sea.bench.advance(1);

      SeaborneCueSpy.Sent siphon = spy.named("drowned_siphon").getFirst();
      assertThat(siphon.args().vector("from", null)).isEqualTo(DrownedSiphon.hand(drowned.location()));
      assertThat(spy.named("trident_wrench")).isEmpty();
    }
  }

  private FakeLiving drowned() {
    FakeLiving drowned = sea.bench.world.add(new FakeLiving(Id.minecraft("drowned"), new Loc(sea.bench.world, 3.5D, SignatureBench.Y, 0.5D)));
    drowned.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("trident", 250).enchant("loyalty", 2));
    drowned.setHealth(0D);
    drowned.setDead(true);
    return drowned;
  }
}
