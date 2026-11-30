package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Crafting, third ability: Chain Fitter cuts shield wear per chain piece. */
class ChainFitterTest {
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
  void fourChainPiecesAtTheTopLevelCutWearByTwoFifths() {
    shield.ability(AbilitySlot.THIRD, 3, ChainFitter.class);
    shieldWith(0);
    wearChain(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);

    assertThat(wear(10).damage()).isEqualTo(6);
  }

  @Test
  void onePieceAtTheFirstLevelCutsAFifth() {
    shield.ability(AbilitySlot.THIRD, 1, ChainFitter.class);
    shieldWith(0);
    wearChain(EquipmentSlot.CHEST);

    assertThat(wear(20).damage()).isEqualTo(19);
  }

  @Test
  void withoutChainTheWearStays() {
    shield.ability(AbilitySlot.THIRD, 3, ChainFitter.class);
    shieldWith(0);

    assertThat(wear(10).damage()).isEqualTo(10);
  }

  private void wearChain(EquipmentSlot... slots) {
    for (EquipmentSlot slot : slots) {
      String piece = switch (slot) {
        case HEAD -> "chainmail_helmet";
        case CHEST -> "chainmail_chestplate";
        case LEGS -> "chainmail_leggings";
        default -> "chainmail_boots";
      };
      shield.bench.player.setEquipment(slot, FakeItem.of(piece));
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
