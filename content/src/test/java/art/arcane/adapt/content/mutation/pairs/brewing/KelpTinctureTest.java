package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBrewingStand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Seaborne, second ability: Kelp Tincture brews Brine and Tide Draughts. */
class KelpTinctureTest {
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
  void aTideDraughtGivesTwoMinutesOfDolphinsGrace() {
    bench.ability("brewing", "seaborne", AbilitySlot.SECOND, 1);
    KelpTincture ability = bench.handler("brewing", "seaborne", AbilitySlot.SECOND, KelpTincture.class);

    BrewTestKit.drink(bench, finish(recipe(ability, "nautilus_shell")));

    assertThat(bench.player.effect(BrewTestKit.DOLPHINS_GRACE)).isEqualTo(EffectInstance.of(BrewTestKit.DOLPHINS_GRACE, 2400, 0));
  }

  @Test
  void aBrineDraughtRegeneratesOnlyInWater() {
    bench.ability("brewing", "seaborne", AbilitySlot.SECOND, 3);
    KelpTincture ability = bench.handler("brewing", "seaborne", AbilitySlot.SECOND, KelpTincture.class);

    BrewTestKit.drink(bench, finish(recipe(ability, "dried_kelp")));
    bench.advance(1);
    assertThat(bench.player.effect(BrewTestKit.REGENERATION)).isNull();
    bench.player.setInWater(true);
    bench.advance(41);

    assertThat(bench.player.effect(BrewTestKit.REGENERATION).amplifier()).isEqualTo(1);
  }

  @Test
  void clearingTheRegenerationEndsTheBrineDraught() {
    bench.ability("brewing", "seaborne", AbilitySlot.SECOND, 3);
    KelpTincture ability = bench.handler("brewing", "seaborne", AbilitySlot.SECOND, KelpTincture.class);
    bench.player.setInWater(true);
    BrewTestKit.drink(bench, finish(recipe(ability, "dried_kelp")));
    bench.advance(2);
    assertThat(bench.player.effect(BrewTestKit.REGENERATION)).isNotNull();

    bench.player.removeEffect(BrewTestKit.REGENERATION);
    bench.advance(90);

    assertThat(bench.player.effect(BrewTestKit.REGENERATION)).isNull();
  }

  @Test
  void aPlainAwkwardPotionGivesNothing() {
    bench.ability("brewing", "seaborne", AbilitySlot.SECOND, 3);
    bench.player.setInWater(true);

    BrewTestKit.drink(bench, Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("awkward")));
    bench.advance(41);

    assertThat(bench.player.effect(BrewTestKit.REGENERATION)).isNull();
  }

  private static BrewingRecipe recipe(KelpTincture ability, String reagent) {
    return ability.getBrewingRecipes().stream().filter((BrewingRecipe r) -> r.ingredient().equals(Id.minecraft(reagent)))
        .findFirst().orElseThrow();
  }

  private ItemRef finish(BrewingRecipe recipe) {
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    FakeBrewingStand inside = bench.world.brewingStand(stand.pos());
    inside.setBottle(0, recipe.result().copy());
    bench.adapt.post(new AdaptBrewCompleteEvent(stand, recipe.id().toString(), bench.player.uuid(), 1));
    return inside.bottle(0);
  }
}
