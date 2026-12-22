package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Nether, third ability: Quenching Draught turns a burn into Regeneration on a drink. */
class QuenchingDraughtTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillNether.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aDrinkBeforeTheFightProtectsAgainstFireWithoutGrantingFreeRegeneration() {
    bench.ability("brewing", "nether", AbilitySlot.THIRD, 3);
    drink(BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));
    assertThat(bench.player.effect(Id.minecraft("fire_resistance")).durationTicks()).isEqualTo(600);
    assertThat(bench.player.hasEffect(BrewTestKit.REGENERATION)).isFalse();
  }

  @Test
  void drinkingYourBrewWhileBurningPutsTheFireOutForHalfTheBurnInRegeneration() {
    bench.ability("brewing", "nether", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "nether", AbilitySlot.THIRD, QuenchingDraught.class);
    bench.player.setFireTicks(200);

    drink(BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    assertThat(bench.player.fireTicks()).isZero();
    EffectInstance regen = bench.player.effect(BrewTestKit.REGENERATION);
    assertThat(regen).isNotNull();
    assertThat(regen.durationTicks()).isEqualTo(100);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelGivesASecondPerSecondOfBurnUpToTheCap() {
    bench.ability("brewing", "nether", AbilitySlot.THIRD, 3);
    bench.player.setFireTicks(1000);

    drink(BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    assertThat(bench.player.effect(BrewTestKit.REGENERATION).durationTicks()).isEqualTo(400);
  }

  @Test
  void aPotionSomeoneElseBrewedLeavesTheFire() {
    bench.ability("brewing", "nether", AbilitySlot.THIRD, 3);
    bench.player.setFireTicks(200);

    drink(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness")));

    assertThat(bench.player.fireTicks()).isEqualTo(200);
    assertThat(bench.player.effect(BrewTestKit.REGENERATION)).isNull();
  }

  @Test
  void aPlayerWithoutTheAbilityKeepsBurning() {
    bench.kit.mutate("brewing", "nether");
    bench.player.setFireTicks(200);

    drink(BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    assertThat(bench.player.fireTicks()).isEqualTo(200);
  }

  private void drink(ItemRef potion) {
    bench.adapt.post(new PlayerItemConsumeEvent(bench.player, potion, Hand.MAIN_HAND, null));
  }
}
