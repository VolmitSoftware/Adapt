package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Hunter leading Enchanting, third ability: Rune Trail reads a trailed mob's enchantments. */
class RuneTrailTest {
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
  void onlyReadingTheMarkedGearOpensTheDamageBonus() {
    hunter.relearn(AbilitySlot.THIRD, 3);
    HunterMob quarry = follow(true);
    hunter.tick(AbilitySlot.THIRD);
    double studied = hunter.bench.kit.hit(hunter.bench.player, quarry, 5D, false).damage();
    trail.wounds.forget(hunter.bench.player.uuid());
    double ordinary = hunter.bench.kit.hit(hunter.bench.player, quarry, 5D, false).damage();
    assertThat(studied).isCloseTo(ordinary * 1.4D, within(1.0E-6D));
  }

  @Test
  void theFirstLevelNamesOneEnchantment() {
    hunter.relearn(AbilitySlot.THIRD, 1);
    follow(true);

    hunter.tick(AbilitySlot.THIRD);

    assertThat(hunter.bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Protection 2")
        .doesNotContain("Thorns"));
  }

  @Test
  void theTopLevelNamesThemAll() {
    hunter.relearn(AbilitySlot.THIRD, 3);
    follow(true);

    hunter.tick(AbilitySlot.THIRD);

    assertThat(hunter.bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Protection 2")
        .contains("Thorns 1"));
  }

  @Test
  void anUntrailedMobIsNotRead() {
    hunter.relearn(AbilitySlot.THIRD, 3);
    follow(false);

    hunter.tick(AbilitySlot.THIRD);

    assertThat(hunter.bench.player.actionBars()).noneSatisfy((String bar) -> assertThat(bar).contains("Protection"));
  }

  private HunterMob follow(boolean trailed) {
    HunterMob zombie = hunter.zombie(0.5D, 6.5D);
    FakeItem helmet = FakeItem.of("iron_helmet");
    helmet.setEnchantment(Id.minecraft("protection"), 2);
    zombie.setEquipment(EquipmentSlot.HEAD, helmet);
    FakeItem chest = FakeItem.of("iron_chestplate");
    chest.setEnchantment(Id.minecraft("thorns"), 1);
    zombie.setEquipment(EquipmentSlot.CHEST, chest);
    if (trailed) {
      trail.wounds.mark(hunter.bench.player, zombie, 2_000L, 32D, 64);
    }
    return zombie;
  }
}
