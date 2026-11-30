package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Enchanting, second ability: Thorny Double turns your Thorns and Fire Aspect on decoy hunters. */
class ThornyDoubleTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMobStrikingTheDecoyTakesYourArmorsThorns() {
    bench.ability("stealth", "enchanting", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("stealth", "enchanting", AbilitySlot.SECOND, ThornyDouble.class)).isNotNull();
    ItemRef chest = bench.platform.host().items().create(Id.minecraft("iron_chestplate"));
    chest.setEnchantment(Id.minecraft("thorns"), 2);
    bench.player.setEquipment(EquipmentSlot.CHEST, chest);
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob mob = PairTests.mob(bench);

    PairTests.strike(bench, mob, decoy, 4D);

    assertThat(mob.damageTaken()).isEqualTo(2D);
  }

  @Test
  void fireAspectBurnsHuntersFromLevelTwo() {
    bench.ability("stealth", "enchanting", AbilitySlot.SECOND, 2);
    ItemRef sword = bench.platform.host().items().create(Id.minecraft("iron_sword"));
    sword.setEnchantment(Id.minecraft("fire_aspect"), 1);
    bench.player.holding(sword);
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob mob = PairTests.mob(bench);

    PairTests.strike(bench, mob, decoy, 4D);

    assertThat(mob.fireTicks()).isGreaterThan(0);
  }

  @Test
  void plainGearReflectsNothing() {
    bench.ability("stealth", "enchanting", AbilitySlot.SECOND, 3);
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob mob = PairTests.mob(bench);

    PairTests.strike(bench, mob, decoy, 4D);

    assertThat(mob.damageTaken()).isZero();
  }
}
