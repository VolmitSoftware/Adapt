package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Seaborne, first ability: Cold Steep speeds wet stands and stretches potions drunk wet. */
class ColdSteepTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillSeaborne.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aPotionFromAWetStandLastsLongerDrunkInWater() {
    bench.ability("brewing", "seaborne", AbilitySlot.FIRST, 1);
    bench.handler("brewing", "seaborne", AbilitySlot.FIRST, ColdSteep.class);
    ItemRef potion = brew(true);
    bench.player.setInWater(true);

    PlayerItemConsumeEvent drink = BrewTestKit.drink(bench, potion);

    assertThat(Brews.effects(drink.item())).contains(EffectInstance.of(BrewTestKit.SPEED, 4140, 0));
  }

  @Test
  void drunkDryItLastsAsUsual() {
    bench.ability("brewing", "seaborne", AbilitySlot.FIRST, 3);
    ItemRef potion = brew(true);

    PlayerItemConsumeEvent drink = BrewTestKit.drink(bench, potion);

    assertThat(drink.item().potionContents().orElseThrow().customEffects()).isEmpty();
  }

  @Test
  void aDryStandMarksNothing() {
    bench.ability("brewing", "seaborne", AbilitySlot.FIRST, 3);
    ItemRef potion = brew(false);
    bench.player.setInWater(true);

    PlayerItemConsumeEvent drink = BrewTestKit.drink(bench, potion);

    assertThat(drink.item().potionContents().orElseThrow().customEffects()).isEmpty();
  }

  private ItemRef brew(boolean wet) {
    bench.world.set(1, SignatureBench.Y, 3, wet ? "water" : "stone");
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    BlockOwners.setOwner(stand, bench.player.uuid());
    List<ItemRef> results = new ArrayList<>(List.of(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness"))));
    return bench.adapt.post(new BrewEvent(stand, FakeItem.of("sugar"), List.of(), results, 10, 0)).results().get(0);
  }
}
