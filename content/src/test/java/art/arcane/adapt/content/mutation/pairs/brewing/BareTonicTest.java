package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Unarmed, third ability: Bare Tonic stretches your brews while you wear no armor. */
class BareTonicTest {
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
  void withNoArmorYourBrewLastsAFifthLonger() {
    bench.ability("brewing", "unarmed", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "unarmed", AbilitySlot.THIRD, BareTonic.class);

    PlayerItemConsumeEvent drink = BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    assertThat(Brews.effects(drink.item())).contains(EffectInstance.of(BrewTestKit.SPEED, 4320, 0));
  }

  @Test
  void theTopLevelAddsHalf() {
    bench.ability("brewing", "unarmed", AbilitySlot.THIRD, 3);

    PlayerItemConsumeEvent drink = BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    assertThat(Brews.effects(drink.item())).contains(EffectInstance.of(BrewTestKit.SPEED, 5400, 0));
  }

  @Test
  void aHelmetKeepsTheBrewAsItIs() {
    bench.ability("brewing", "unarmed", AbilitySlot.THIRD, 3);
    bench.player.inventory().setArmor(EquipmentSlot.HEAD, FakeItem.of("iron_helmet"));

    PlayerItemConsumeEvent drink = BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    assertThat(drink.item().potionContents().orElseThrow().customEffects()).isEmpty();
  }
}
