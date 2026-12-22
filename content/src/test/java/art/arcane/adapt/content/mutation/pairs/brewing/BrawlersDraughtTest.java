package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.item.ItemRef;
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

/** Brewing leading Unarmed, second ability: Brawler's Draught strengthens bare hands only. */
class BrawlersDraughtTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillUnarmed.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void theDraughtAddsStrengthTwoToBareHandHits() {
    bench.ability("brewing", "unarmed", AbilitySlot.SECOND, 1);
    BrawlersDraught ability = bench.handler("brewing", "unarmed", AbilitySlot.SECOND, BrawlersDraught.class);
    BrewTestKit.drink(bench, finish(ability));
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);

    assertThat(bench.kit.hit(bench.player, zombie, 2D, false).damage()).isEqualTo(8D);
  }

  @Test
  void theTopLevelBrewsStrengthThreeForThreeMinutes() {
    bench.ability("brewing", "unarmed", AbilitySlot.SECOND, 3);
    BrawlersDraught ability = bench.handler("brewing", "unarmed", AbilitySlot.SECOND, BrawlersDraught.class);

    ItemRef draught = finish(ability);

    assertThat(draught.data().get(BrawlersDraught.BRAWL_LEVEL)).isEqualTo(3);
    assertThat(draught.data().get(BrawlersDraught.BRAWL_TICKS)).isEqualTo(3600);
  }

  @Test
  void aWeaponInHandGetsNoStrength() {
    bench.ability("brewing", "unarmed", AbilitySlot.SECOND, 1);
    BrawlersDraught ability = bench.handler("brewing", "unarmed", AbilitySlot.SECOND, BrawlersDraught.class);
    BrewTestKit.drink(bench, finish(ability));
    bench.player.holding(FakeItem.of("iron_sword"));
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);

    assertThat(bench.kit.hit(bench.player, zombie, 2D, false).damage()).isEqualTo(2D);
  }

  private ItemRef finish(BrawlersDraught ability) {
    BrewingRecipe recipe = ability.getBrewingRecipes().get(0);
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    FakeBrewingStand inside = bench.world.brewingStand(stand.pos());
    inside.setBottle(0, recipe.result().copy());
    bench.adapt.post(new AdaptBrewCompleteEvent(stand, recipe.id().toString(), bench.player.uuid(), 1));
    return inside.bottle(0);
  }
}
