package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.Id;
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

/** Unarmed leading Rift, second ability: Pocket Disarm drops disarmed items into the ender chest. */
class PocketDisarmTest {
  private static final Id SWORD = Id.minecraft("iron_sword");
  private static final Id SHIELD = Id.minecraft("shield");

  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillRift.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFullEnderChestSendsTheActualSwordToYourPack() {
    bench.ability("unarmed", "rift", AbilitySlot.SECOND, 1);
    for (int slot = 0; slot < bench.player.enderChest().size(); slot++) {
      bench.player.enderChest().setItem(slot, new FakeItem(Id.minecraft("stone"), 64));
    }
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_sword"));
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 1F);
    moves.finish(zombie, 1);
    assertThat(bench.count(Id.minecraft("iron_sword"))).isOne();
    assertThat(bench.world.items()).noneMatch((item) -> item.isValid() && item.item().type().equals(Id.minecraft("iron_sword")));
  }

  @Test
  void aDisarmedWeaponGoesToTheEnderChestAtTheFirstLevel() {
    bench.ability("unarmed", "rift", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("unarmed", "rift", AbilitySlot.SECOND, PocketDisarm.class)).isNotNull();
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_sword"));
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 1F);

    moves.finish(zombie, 1);

    assertThat(bench.player.enderChest().contains(SWORD, 1)).isTrue();
    assertThat(bench.world.items()).noneMatch((item) -> item.isValid() && item.item().type().equals(SWORD));
  }

  @Test
  void aShieldStaysOnTheGroundUntilTheSecondLevel() {
    bench.ability("unarmed", "rift", AbilitySlot.SECOND, 1);
    zombie.setEquipment(EquipmentSlot.OFF_HAND, FakeItem.of("shield"));
    zombie.setEquipmentDropChance(EquipmentSlot.OFF_HAND, 1F);

    moves.finish(zombie, 1);

    assertThat(bench.player.enderChest().contains(SHIELD, 1)).isFalse();
  }

  @Test
  void theTopLevelTakesAnyHeldItem() {
    bench.ability("unarmed", "rift", AbilitySlot.SECOND, 3);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("bread"));
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 1F);

    moves.finish(zombie, 1);

    assertThat(bench.player.enderChest().contains(Id.minecraft("bread"), 1)).isTrue();
  }
}
