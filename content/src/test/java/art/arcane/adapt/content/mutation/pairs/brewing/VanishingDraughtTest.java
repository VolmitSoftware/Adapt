package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillStealth;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Brewing leading Stealth, second ability: Vanishing Draught drops a decoy when you drink Invisibility sneaking. */
class VanishingDraughtTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillStealth.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void drinkingYourInvisibilityWhileSneakingDropsADecoy() {
    bench.ability("brewing", "stealth", AbilitySlot.SECOND, 1);
    bench.handler("brewing", "stealth", AbilitySlot.SECOND, VanishingDraught.class);
    bench.player.setSneaking(true);

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "invisibility"));

    assertThat(decoy().hasActiveDecoy(bench.player.uuid())).isTrue();
  }

  @Test
  void standingUpDropsNoDecoy() {
    bench.ability("brewing", "stealth", AbilitySlot.SECOND, 3);

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "invisibility"));

    assertThat(decoy().hasActiveDecoy(bench.player.uuid())).isFalse();
  }

  @Test
  void anotherBrewDropsNoDecoy() {
    bench.ability("brewing", "stealth", AbilitySlot.SECOND, 3);
    bench.player.setSneaking(true);

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    assertThat(decoy().hasActiveDecoy(bench.player.uuid())).isFalse();
  }

  private static StealthShadowDecoy decoy() {
    return PairAbility.owned(StealthShadowDecoy.ID, StealthShadowDecoy.class);
  }
}
