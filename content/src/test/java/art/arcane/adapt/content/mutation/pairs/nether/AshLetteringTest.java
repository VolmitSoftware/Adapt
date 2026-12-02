package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;

import java.util.ArrayList;
import java.util.List;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class AshLetteringTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillEnchanting.class, "enchanting");
    NetherBench.disable(Id.adapt("enchanting/arcane_siphon"));
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aBurningKillLeavesItsBestEnchantmentAsABook() {
    AshLettering ability = nether.learn(AbilitySlot.FIRST, 1, AshLettering.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    nether.bench.player.setFireTicks(100);

    List<ItemRef> drops = kill(true);

    assertThat(drops).hasSize(1);
    assertThat(drops.getFirst().storedEnchantments()).containsEntry(Id.minecraft("sharpness"), 4);
  }

  @Test
  void eachLevelRollsItsOwnChance() {
    AshLettering ability = nether.learn(AbilitySlot.FIRST, 2, AshLettering.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 0D, 1D};
    nether.bench.player.setFireTicks(100);

    assertThat(kill(true)).isEmpty();
  }

  @Test
  void aMobThatWasNotBurningLeavesNothing() {
    AshLettering ability = nether.learn(AbilitySlot.FIRST, 3, AshLettering.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    nether.bench.player.setFireTicks(100);

    assertThat(kill(false)).isEmpty();
  }

  @Test
  void gearThatDropsAnywayIsNotCopiedIntoABook() {
    AshLettering ability = nether.learn(AbilitySlot.FIRST, 1, AshLettering.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    nether.bench.player.setFireTicks(100);
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);
    ItemRef sword = FakeItem.tool("iron_sword", 250).enchant("sharpness", 4);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, sword);
    List<ItemRef> drops = new ArrayList<>();
    drops.add(sword.copy());

    List<ItemRef> after = kill(zombie, true, drops);

    assertThat(after).hasSize(1);
    assertThat(after.getFirst().storedEnchantments()).isEmpty();
  }

  private List<ItemRef> kill(boolean burning) {
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_sword", 250).enchant("sharpness", 4).enchant("unbreaking", 1));
    return kill(zombie, burning, new ArrayList<>());
  }

  private List<ItemRef> kill(FakeLiving zombie, boolean burning, List<ItemRef> drops) {
    zombie.setFireTicks(burning ? 60 : 0);
    zombie.setDead(true);
    return nether.bench.adapt.post(new EntityDeathEvent(zombie, nether.bench.player, nether.bench.player, nether.bench.player,
        DamageCause.ENTITY_ATTACK, drops, 0)).drops();
  }
}
