package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Pickaxe, first ability: Cobble Patch pays shield wear in stone. */
class CobblePatchTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "pickaxe", SkillPickaxes.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void theTopLevelPaysEveryWearInStoneAndMendsTen() {
    shield.ability(AbilitySlot.FIRST, 3, CobblePatch.class);
    shieldWith(30);
    shield.bench.player.inventory().addItem(new FakeItem(Id.minecraft("cobblestone"), 5));

    assertThat(wear(3).damage()).isZero();
    shield.bench.advance(1);

    assertThat(carried("cobblestone")).isEqualTo(4);
    assertThat(shield.bench.player.inventory().offHand().damage()).isEqualTo(20);
  }

  @Test
  void deepslateCountsAtTheFirstLevel() {
    shield.ability(AbilitySlot.FIRST, 1, CobblePatch.class);
    shieldWith(30);
    shield.bench.player.inventory().addItem(new FakeItem(Id.minecraft("cobbled_deepslate"), 64));
    int paid = 0;
    for (int hit = 0; hit < 60; hit++) {
      paid += wear(1).damage() == 0 ? 1 : 0;
    }

    assertThat(paid).isBetween(5, 45);
  }

  @Test
  void withoutStoneTheShieldWears() {
    shield.ability(AbilitySlot.FIRST, 3, CobblePatch.class);
    shieldWith(30);

    assertThat(wear(3).damage()).isEqualTo(3);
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
