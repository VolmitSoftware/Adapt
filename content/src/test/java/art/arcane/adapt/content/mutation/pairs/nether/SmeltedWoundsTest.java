package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class SmeltedWoundsTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillCrafting.class, "crafting");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aLeechMomentSmeltsRawOre() {
    SmeltedWounds ability = nether.learn(AbilitySlot.THIRD, 1, SmeltedWounds.class);
    ability.getConfig().leechChance = 1D;
    nether.bench.player.inventory().addItem(FakeItem.of("raw_iron").copyWithAmount(3));

    nether.burn(1D);

    assertThat(nether.bench.count(Id.minecraft("iron_ingot"))).isEqualTo(1);
    assertThat(nether.bench.count(Id.minecraft("raw_iron"))).isEqualTo(2);
  }

  @Test
  void theTopLevelSmeltsThree() {
    SmeltedWounds ability = nether.learn(AbilitySlot.THIRD, 3, SmeltedWounds.class);
    ability.getConfig().leechChance = 1D;
    nether.bench.player.inventory().addItem(FakeItem.of("raw_gold").copyWithAmount(5));

    nether.burn(1D);

    assertThat(nether.bench.count(Id.minecraft("gold_ingot"))).isEqualTo(3);
  }

  @Test
  void otherItemsStay() {
    SmeltedWounds ability = nether.learn(AbilitySlot.THIRD, 3, SmeltedWounds.class);
    ability.getConfig().leechChance = 1D;
    nether.bench.player.inventory().addItem(FakeItem.of("cobblestone").copyWithAmount(5));

    nether.burn(1D);

    assertThat(nether.bench.count(Id.minecraft("cobblestone"))).isEqualTo(5);
  }

  @Test
  void mixedOreGrantsOneAbsorptionTierPerIngot() {
    SmeltedWounds ability = nether.learn(AbilitySlot.THIRD, 3, SmeltedWounds.class);
    ability.getConfig().leechChance = 1D;
    nether.bench.player.inventory().addItem(FakeItem.of("raw_iron"));
    nether.bench.player.inventory().addItem(FakeItem.of("raw_gold").copyWithAmount(2));

    nether.burn(1D);

    EffectInstance shield = nether.bench.player.effect(Id.minecraft("absorption"));
    assertThat(shield).isNotNull();
    assertThat(shield.amplifier()).isEqualTo(2);
    assertThat(shield.durationTicks()).isEqualTo(200);
  }

  @Test
  void aSingleIngotDoesNotReplaceStrongerAbsorption() {
    SmeltedWounds ability = nether.learn(AbilitySlot.THIRD, 1, SmeltedWounds.class);
    ability.getConfig().leechChance = 1D;
    nether.bench.player.inventory().addItem(FakeItem.of("raw_copper"));
    Id absorption = Id.minecraft("absorption");
    nether.bench.player.addEffect(EffectInstance.of(absorption, 300, 3));

    nether.burn(1D);

    assertThat(nether.bench.player.effect(absorption).amplifier()).isEqualTo(3);
  }
}
