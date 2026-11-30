package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.item.ItemRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Excavation, first ability: Haunted Graves dresses grave mobs in one enchanted piece and pays more for them. */
class HauntedGravesTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillExcavation.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void aGraveMobRaisedAgainstYouWearsOneEnchantedPiece() {
    bench.ability("enchanting", "excavation", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("enchanting", "excavation", AbilitySlot.FIRST, HauntedGraves.class)).isNotNull();

    assertThat(enchantedPieces(raise(true))).isEqualTo(1);
  }

  @Test
  void killingAHauntedGraveMobPaysThreeTimesAtTheTopLevel() {
    bench.ability("enchanting", "excavation", AbilitySlot.FIRST, 3);
    TestMob mob = raise(true);

    assertThat(Moves.death(bench, mob, bench.player, 10).droppedExp()).isEqualTo(35);
  }

  @Test
  void anOrdinaryMobStaysBareAndPaysAsUsual() {
    bench.ability("enchanting", "excavation", AbilitySlot.FIRST, 3);
    TestMob mob = raise(false);

    assertThat(enchantedPieces(mob)).isZero();
    assertThat(Moves.death(bench, mob, bench.player, 10).droppedExp()).isEqualTo(10);
  }

  private TestMob raise(boolean grave) {
    TestMob mob = TestMob.spawn(bench.platform, "zombie", 3D, 0D);
    if (grave) {
      mob.data().set(DataKey.adapt("excavation_grave_mob", DataCodecs.BYTE), (byte) 1);
    }
    mob.setTarget(bench.player);
    bench.adapt.post(new CreatureSpawnEvent(mob, mob.location(), null));
    return mob;
  }

  private static int enchantedPieces(TestMob mob) {
    int count = 0;
    for (EquipmentSlot slot : EquipmentSlot.values()) {
      ItemRef worn = mob.equipment(slot);
      if (worn != null && !worn.isEmpty() && !worn.enchantments().isEmpty()) {
        count++;
      }
    }
    return count;
  }
}
