package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.crafting.Forging;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Crafting, first ability: Riveted Guard spends planks and iron on shield wear. */
class RivetedGuardTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "crafting", SkillCrafting.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aNuggetCanTakeTheWear() {
    shield.ability(AbilitySlot.FIRST, 3, RivetedGuard.class);
    shieldWith(0);
    shield.bench.player.inventory().addItem(new FakeItem(Id.minecraft("iron_nugget"), 64));
    int paid = 0;
    for (int hit = 0; hit < 40; hit++) {
      paid += wear(2).damage() == 0 ? 1 : 0;
    }

    assertThat(paid).isBetween(8, 36);
    assertThat(carried("iron_nugget")).isEqualTo(64 - paid);
  }

  @Test
  void planksPayAtTheFirstLevelToo() {
    shield.ability(AbilitySlot.FIRST, 1, RivetedGuard.class);
    shieldWith(0);
    shield.bench.player.inventory().addItem(new FakeItem(Id.minecraft("oak_planks"), 64));
    int paid = 0;
    for (int hit = 0; hit < 80; hit++) {
      paid += wear(2).damage() == 0 ? 1 : 0;
    }

    assertThat(paid).isPositive();
    assertThat(carried("oak_planks")).isEqualTo(64 - paid);
  }

  @Test
  void aTunedMasterworkShieldMendsWhenAMaterialTakesTheWear() {
    shield.ability(AbilitySlot.FIRST, 3, RivetedGuard.class);
    ItemRef tuned = Forging.mark(FakeItem.tool("shield", 336), 40);
    tuned.setDamage(100);
    shield.bench.player.inventory().setOffHand(tuned);
    shield.bench.player.inventory().addItem(new FakeItem(Id.minecraft("iron_nugget"), 64));
    int paid = 0;
    for (int hit = 0; hit < 20 && paid == 0; hit++) {
      paid += wear(2).damage() == 0 ? 1 : 0;
    }

    shield.bench.advance(2);

    assertThat(paid).isEqualTo(1);
    assertThat(shield.bench.player.inventory().offHand().damage()).isEqualTo(100 - 20);
  }

  @Test
  void withoutMaterialsTheShieldWears() {
    shield.ability(AbilitySlot.FIRST, 3, RivetedGuard.class);
    shieldWith(0);
    for (int hit = 0; hit < 20; hit++) {
      assertThat(wear(2).damage()).isEqualTo(2);
    }
  }

  private FakeItem shieldWith(int damage) {
    FakeItem shield = FakeItem.tool("shield", 336);
    shield.setDamage(damage);
    shield().bench.player.inventory().setOffHand(shield);
    return shield;
  }

  private PlayerItemDamageEvent wear(int amount) {
    return shield().bench.adapt.post(new PlayerItemDamageEvent(shield().bench.player, shield().bench.player.inventory().offHand(), amount, amount));
  }

  private int carried(String item) {
    return shield().bench.count(Id.minecraft(item));
  }

  private ShieldBench shield() {
    return shield;
  }
}
