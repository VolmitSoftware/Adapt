package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Crafting, third ability: Mended Moment rewinds armor wear on a save. */
class MendedMomentTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSaveGivesBackTheRecentWear() {
    bench.ability("chronos", "crafting", AbilitySlot.THIRD, 1);
    GuardBench.learnGuard(bench);
    ItemRef chest = FakeItem.tool("iron_chestplate", 240);
    bench.player.setEquipment(EquipmentSlot.CHEST, chest);
    wear(chest, 7);

    GuardBench.lethalHit(bench, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D));

    assertThat(bench.player.equipment(EquipmentSlot.CHEST).damage()).isZero();
  }

  @Test
  void wearIsKeptWithoutASave() {
    bench.ability("chronos", "crafting", AbilitySlot.THIRD, 3);
    ItemRef chest = FakeItem.tool("iron_chestplate", 240);
    bench.player.setEquipment(EquipmentSlot.CHEST, chest);
    wear(chest, 7);

    GuardBench.lethalHit(bench, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D));

    assertThat(bench.player.equipment(EquipmentSlot.CHEST).damage()).isEqualTo(7);
  }

  private void wear(ItemRef item, int amount) {
    bench.adapt.post(new PlayerItemDamageEvent(bench.player, item, amount, amount));
    item.setDamage(item.damage() + amount);
  }
}
