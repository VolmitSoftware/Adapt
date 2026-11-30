package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Herbalism, second ability: Flower Oil lays a flower effect on the sword at the ritual. */
class FlowerOilTest {
  @TempDir
  Path data;

  private HoningBench swords;

  @BeforeEach
  void start() {
    swords = new HoningBench(data, SkillHerbalism.class);
    swords.bench.player.setLevel(10);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aWitherRoseOilsTheBladeAndItsHitsWither() {
    swords.ability("herbalism", AbilitySlot.SECOND, 1);
    swords.bench.handler("swords", "herbalism", AbilitySlot.SECOND, FlowerOil.class);
    swords.ritual(1);
    swords.bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("wither_rose"), 1));

    swords.grind();
    FakeLiving zombie = MutationKit.zombie(swords.bench.world, 1.5D, 61D, 0.5D);
    swords.bench.kit.hit(swords.bench.player, zombie, 2D, false);

    assertThat(FlowerOil.activeOil(swords.bench.player.inventory().mainHand())).isEqualTo(Id.minecraft("wither"));
    assertThat(zombie.hasEffect(Id.minecraft("wither"))).isTrue();
    assertThat(swords.bench.player.inventory().offHand().isEmpty()).isTrue();
  }

  @Test
  void otherOffHandItemsOilNothing() {
    swords.ability("herbalism", AbilitySlot.SECOND, 3);
    swords.ritual(1);
    swords.bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("dandelion"), 1));

    swords.grind();

    assertThat(FlowerOil.activeOil(swords.bench.player.inventory().mainHand())).isNull();
  }

  @Test
  void flowersMapToTheirEffects() {
    assertThat(FlowerOil.oilOf(new FakeItem(Id.minecraft("lily_of_the_valley"), 1))).isEqualTo(Id.minecraft("poison"));
    assertThat(FlowerOil.oilOf(new FakeItem(Id.minecraft("oxeye_daisy"), 1))).isEqualTo(Id.minecraft("regeneration"));
  }
}
