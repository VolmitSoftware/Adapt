package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Rift, first ability: Bottled Blink brews a Rift Potion that blinks you or flings mobs. */
class BottledBlinkTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillRift.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void drinkingTheRiftPotionBlinksYouForward() {
    bench.ability("brewing", "rift", AbilitySlot.FIRST, 1);
    BottledBlink ability = bench.handler("brewing", "rift", AbilitySlot.FIRST, BottledBlink.class);
    floor();
    Loc before = bench.player.location();

    BrewTestKit.drink(bench, riftPotion(ability));

    assertThat(bench.player.location().distance(before)).isGreaterThan(1D);
  }

  @Test
  void aSplashOfItFlingsTheMobsItHitsAway() {
    bench.ability("brewing", "rift", AbilitySlot.FIRST, 3);
    BottledBlink ability = bench.handler("brewing", "rift", AbilitySlot.FIRST, BottledBlink.class);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
    ItemRef splash = riftPotion(ability).copyAs(Id.minecraft("splash_potion"));

    BrewTestKit.splash(bench, splash, new Loc(bench.world, 3.5D, SignatureBench.Y, 0.5D), zombie);

    assertThat(zombie.velocity().x()).isGreaterThan(0D);
  }

  @Test
  void aPlainAwkwardPotionDoesNotBlink() {
    bench.ability("brewing", "rift", AbilitySlot.FIRST, 3);
    floor();
    Loc before = bench.player.location();

    BrewTestKit.drink(bench, Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("awkward")));

    assertThat(bench.player.location()).isEqualTo(before);
  }

  private ItemRef riftPotion(BottledBlink ability) {
    BrewingRecipe recipe = ability.getBrewingRecipes().get(0);
    assertThat(recipe.ingredient()).isEqualTo(Id.minecraft("ender_pearl"));
    return recipe.result().copy();
  }

  private void floor() {
    for (int x = -2; x <= 12; x++) {
      for (int z = -3; z <= 3; z++) {
        bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }
  }
}
