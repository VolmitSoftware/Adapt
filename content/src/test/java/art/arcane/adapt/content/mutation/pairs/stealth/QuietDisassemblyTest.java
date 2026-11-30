package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Crafting, first ability: Quiet Disassembly takes apart a mob's weapon. */
class QuietDisassemblyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anUnseenHitTakesTheSwordApartIntoYourInventory() {
    bench.ability("stealth", "crafting", AbilitySlot.FIRST, 1);
    QuietDisassembly ability = bench.handler("stealth", "crafting", AbilitySlot.FIRST, QuietDisassembly.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    PairTests.unseen(bench);
    StealthPairMob mob = armed();

    bench.kit.hit(bench.player, mob, 4D, false);

    assertThat(mob.equipment(EquipmentSlot.MAIN_HAND).isEmpty()).isTrue();
    assertThat(bench.player.inventory().contains(Id.minecraft("iron_ingot"), 1)).isTrue();
  }

  @Test
  void aSeenHitLeavesTheWeapon() {
    bench.ability("stealth", "crafting", AbilitySlot.FIRST, 3);
    bench.handler("stealth", "crafting", AbilitySlot.FIRST, QuietDisassembly.class).getConfig().chanceByLevel =
        new double[]{1D, 1D, 1D};
    StealthPairMob mob = armed();

    bench.kit.hit(bench.player, mob, 4D, false);

    assertThat(mob.equipment(EquipmentSlot.MAIN_HAND).type()).isEqualTo(Id.minecraft("iron_sword"));
  }

  private StealthPairMob armed() {
    StealthPairMob mob = PairTests.mob(bench);
    mob.setEquipment(EquipmentSlot.MAIN_HAND, bench.platform.host().items().create(Id.minecraft("iron_sword")));
    return mob;
  }
}
