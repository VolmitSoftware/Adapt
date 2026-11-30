package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Enchanting, third ability: Cleansing Splash washes curses off dropped items. */
class CleansingSplashTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillEnchanting.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private BlockRef stand() {
    return bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
  }

  private void complete(BlockRef stand, BrewingRecipe recipe) {
    bench.adapt.post(new AdaptBrewCompleteEvent(stand, recipe.id().toString(), bench.player.uuid(), 1));
  }

  @Test
  void aHealingSplashWashesVanishingAtTheTopLevel() {
    bench.ability("brewing", "enchanting", AbilitySlot.THIRD, 3);
    bench.handler("brewing", "enchanting", AbilitySlot.THIRD, CleansingSplash.class);
    FakeItemEntity sword = cursed();

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "healing"), sword.location());

    assertThat(sword.item().enchantmentLevel(Id.minecraft("vanishing_curse"))).isZero();
    assertThat(sword.item().enchantmentLevel(Id.minecraft("sharpness"))).isEqualTo(2);
  }

  @Test
  void theFirstLevelCanMiss() {
    bench.ability("brewing", "enchanting", AbilitySlot.THIRD, 1);
    CleansingSplash ability = bench.handler("brewing", "enchanting", AbilitySlot.THIRD, CleansingSplash.class);
    ability.getConfig().chanceByLevel = new double[]{0D, 0D, 0D};
    FakeItemEntity sword = cursed();

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "healing"), sword.location());

    assertThat(sword.item().enchantmentLevel(Id.minecraft("vanishing_curse"))).isEqualTo(1);
  }

  @Test
  void aPoisonSplashWashesNothing() {
    bench.ability("brewing", "enchanting", AbilitySlot.THIRD, 3);
    FakeItemEntity sword = cursed();

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), sword.location());

    assertThat(sword.item().enchantmentLevel(Id.minecraft("vanishing_curse"))).isEqualTo(1);
  }

  private FakeItemEntity cursed() {
    ItemRef item = FakeItem.of("iron_sword");
    item.setEnchantment(Id.minecraft("vanishing_curse"), 1);
    item.setEnchantment(Id.minecraft("sharpness"), 2);
    return bench.world.add(new FakeItemEntity(new Loc(bench.world, 4.5D, SignatureBench.Y, 0.5D), item));
  }
}
