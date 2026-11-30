package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Enchanting, first ability: Enchanted Quarry siphons a trailed mob's enchantment into a book. */
class EnchantedQuarryTest {
  private static final Id PROTECTION = Id.minecraft("protection");

  @TempDir
  Path data;

  private HunterBench hunter;
  private StalkersTrail trail;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "enchanting", SkillEnchanting.class);
    hunter.mutateOnly();
    trail = hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void theTopLevelAlwaysSiphonsTheEnchantment() {
    hunter.relearn(AbilitySlot.FIRST, 3);

    for (int i = 0; i < 20; i++) {
      killArmoured(true);
    }

    assertThat(hunter.count("enchanted_book")).isGreaterThanOrEqualTo(20);
    assertThat(book().storedEnchantments()).containsEntry(PROTECTION, 2);
  }

  @Test
  void theFirstLevelSiphonsSomeOfTheTime() {
    hunter.relearn(AbilitySlot.FIRST, 1);

    for (int i = 0; i < 20; i++) {
      killArmoured(true);
    }

    assertThat(book()).isNotNull();
  }

  @Test
  void anUntrailedMobGetsOnlyArcaneSiphonsOwnRoll() {
    hunter.relearn(AbilitySlot.FIRST, 3);

    for (int i = 0; i < 20; i++) {
      killArmoured(false);
    }

    assertThat(hunter.count("enchanted_book")).isLessThan(20);
  }

  private void killArmoured(boolean trailed) {
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    FakeItem helmet = FakeItem.of("iron_helmet");
    helmet.setEnchantment(PROTECTION, 2);
    zombie.setEquipment(EquipmentSlot.HEAD, helmet);
    if (trailed) {
      trail.wounds.mark(hunter.bench.player, zombie, 2_000L, 32D, 64);
    }
    hunter.kill(zombie);
  }

  private ItemRef book() {
    for (ItemRef item : hunter.bench.player.inventory().contents()) {
      if (item != null && item.type().equals(Id.minecraft("enchanted_book"))) {
        return item;
      }
    }
    return null;
  }
}
