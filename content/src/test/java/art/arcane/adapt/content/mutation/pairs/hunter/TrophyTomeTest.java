package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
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

  @Test
  void aCleanHoglinKillAtTopLevelLeavesSharpnessTwo() {
    sure(3);
    hunter.bench.player.setSneaking(true);

    hunter.kill(hunter.mob("hoglin", 0.5D, 2.5D, EntityTrait.MONSTER, EntityTrait.ANIMAL));

    assertThat(book().storedEnchantments()).containsEntry(Id.minecraft("sharpness"), 2);
  }

  @Test
  void aCleanZoglinKillLeavesSmite() {
    sure(1);
    hunter.bench.player.setSneaking(true);

    hunter.kill(hunter.mob("zoglin", 0.5D, 2.5D, EntityTrait.MONSTER, EntityTrait.UNDEAD));

    assertThat(book().storedEnchantments()).containsEntry(Id.minecraft("smite"), 1);
  }

  @Test
  void anEliteKillRollsAtItsShareOfTheChance() {
    sure(3).eliteChanceShare = 0D;
    hunter.bench.player.setSneaking(true);

    hunter.kill(hunter.mob("ghast", 0.5D, 2.5D, EntityTrait.MONSTER));
    assertThat(book()).isNull();

    hunter.kill(hunter.mob("ravager", 0.5D, 4.5D, EntityTrait.MONSTER));
    assertThat(book().storedEnchantments()).containsEntry(Id.minecraft("sharpness"), 3);
  }

  @Test
  void anIronGolemKillLeavesNoBook() {
    sure(3);
    hunter.bench.player.setSneaking(true);

    hunter.kill(hunter.mob("iron_golem", 0.5D, 2.5D, EntityTrait.GOLEM));

    assertThat(book()).isNull();
  }

  @Test
  void aBredHoglinKillLeavesNoBook() {
    sure(3);
    hunter.bench.player.setSneaking(true);
    HunterMob hoglin = hunter.mob("hoglin", 0.5D, 2.5D, EntityTrait.MONSTER, EntityTrait.ANIMAL);
    MobOrigin.record(hoglin, CreatureSpawnEvent.Reason.BREEDING);

    hunter.kill(hoglin);

    assertThat(book()).isNull();
  }

  @Test
  void anUncleanHoglinKillLeavesNoBook() {
    sure(3);

    hunter.kill(hunter.mob("hoglin", 0.5D, 2.5D, EntityTrait.MONSTER, EntityTrait.ANIMAL));

    assertThat(book()).isNull();
  }

  private TrophyTome.Config sure(int level) {
    hunter.relearn(AbilitySlot.SECOND, level);
    TrophyTome.Config config = hunter.bench.handler("hunter", "enchanting", AbilitySlot.SECOND, TrophyTome.class).getConfig();
    config.chanceByLevel = new double[]{1D, 1D, 1D};
    config.eliteChanceShare = 1D;
    return config;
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
