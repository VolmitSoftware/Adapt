package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Enchanting, second ability: Trophy Tome leaves quarry-made books from clean big game kills. */
class TrophyTomeTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "enchanting", SkillEnchanting.class);
    hunter.mutateOnly();
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aCleanElderGuardianKillLeavesImpaling() {
    sure(1);
    hunter.bench.player.setSneaking(true);

    hunter.kill(hunter.mob("elder_guardian", 0.5D, 2.5D, EntityTrait.MONSTER));

    assertThat(book().storedEnchantments()).containsEntry(Id.minecraft("impaling"), 1);
  }

  @Test
  void theTopLevelBookIsLevelThreeSmiteForTheWither() {
    sure(3);
    hunter.bench.player.setSneaking(true);

    hunter.kill(hunter.mob("wither", 0.5D, 2.5D, EntityTrait.MONSTER, EntityTrait.UNDEAD));

    assertThat(book().storedEnchantments()).containsEntry(Id.minecraft("smite"), 3);
  }

  @Test
  void aCleanZombieKillLeavesNoBook() {
    sure(3);
    hunter.bench.player.setSneaking(true);

    hunter.kill(hunter.zombie(0.5D, 2.5D));

    assertThat(book()).isNull();
  }

  private void sure(int level) {
    hunter.relearn(AbilitySlot.SECOND, level);
    hunter.bench.handler("hunter", "enchanting", AbilitySlot.SECOND, TrophyTome.class).getConfig().chanceByLevel =
        new double[]{1D, 1D, 1D};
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
