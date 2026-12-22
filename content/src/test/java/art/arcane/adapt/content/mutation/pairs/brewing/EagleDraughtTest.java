package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBrewingStand;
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

/** Brewing leading Ranged, second ability: Eagle Draught brews from a spider eye and turns on the far sight. */
class EagleDraughtTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillRanged.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aSpiderEyeBrewsNightVisionIntoAFourMinuteEagleDraught() {
    bench.ability("brewing", "ranged", AbilitySlot.SECOND, 1);
    EagleDraught ability = bench.handler("brewing", "ranged", AbilitySlot.SECOND, EagleDraught.class);
    BrewingRecipe recipe = ability.getBrewingRecipes().get(0);
    assertThat(recipe.ingredient()).isEqualTo(Id.minecraft("spider_eye"));

    ItemRef draught = finish(recipe);

    assertThat(Brews.effects(draught)).containsExactly(EffectInstance.of(BrewTestKit.NIGHT_VISION, 4800, 0).withParticles(true));
  }

  @Test
  void drinkingItTurnsTheSightOnAndTheTopLevelBrewsTwelveMinutes() {
    bench.ability("brewing", "ranged", AbilitySlot.SECOND, 3);
    EagleDraught ability = bench.handler("brewing", "ranged", AbilitySlot.SECOND, EagleDraught.class);
    ItemRef draught = finish(ability.getBrewingRecipes().get(0));

    BrewTestKit.drink(bench, draught);

    assertThat(Brews.effects(draught)).containsExactly(EffectInstance.of(BrewTestKit.NIGHT_VISION, 14400, 0).withParticles(true));
    assertThat(ability.active(bench.player)).isTrue();
  }

  @Test
  void drawingTheBowOnAirSpotsTheMobItAimsAt() {
    bench.ability("brewing", "ranged", AbilitySlot.SECOND, 3);
    EagleDraught ability = bench.handler("brewing", "ranged", AbilitySlot.SECOND, EagleDraught.class);
    BrewTestKit.drink(bench, finish(ability.getBrewingRecipes().get(0)));
    FakeLiving husk = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    ItemRef bow = FakeItem.of("bow");
    bench.player.holding(bow);

    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, bow, null, null,
        null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(husk.effect(Id.minecraft("glowing"))).isNotNull();
  }

  @Test
  void drawingTheBowOnABlockWhoseUseIsDeniedStillSpotsTheMobItAimsAt() {
    bench.ability("brewing", "ranged", AbilitySlot.SECOND, 3);
    EagleDraught ability = bench.handler("brewing", "ranged", AbilitySlot.SECOND, EagleDraught.class);
    BrewTestKit.drink(bench, finish(ability.getBrewingRecipes().get(0)));
    FakeLiving husk = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    ItemRef bow = FakeItem.of("bow");
    bench.player.holding(bow);

    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, bow,
        bench.world.blockAt(0, SignatureBench.Y, 2), BlockFace.NORTH, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(husk.effect(Id.minecraft("glowing"))).isNotNull();
  }

  @Test
  void plainNightVisionLeavesTheSightOff() {
    bench.ability("brewing", "ranged", AbilitySlot.SECOND, 3);
    EagleDraught ability = bench.handler("brewing", "ranged", AbilitySlot.SECOND, EagleDraught.class);

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "night_vision"));

    assertThat(ability.active(bench.player)).isFalse();
  }

  private ItemRef finish(BrewingRecipe recipe) {
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    FakeBrewingStand inside = bench.world.brewingStand(stand.pos());
    inside.setBottle(0, recipe.result().copy());
    bench.adapt.post(new AdaptBrewCompleteEvent(stand, recipe.id().toString(), bench.player.uuid(), 1));
    return inside.bottle(0);
  }
}
