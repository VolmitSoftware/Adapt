package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLastRites;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Brewing leading Trag'Oul, second ability: Life Tincture cuts Last Rites' cooldown on a Bottled Life drink. */
class LifeTinctureTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillTragOul.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void drinkingYourBottledLifeCutsFifteenPercentOfTheWait() {
    bench.ability("brewing", "tragoul", AbilitySlot.SECOND, 1);
    bench.handler("brewing", "tragoul", AbilitySlot.SECOND, LifeTincture.class);
    bench.upgrade("tragoul", Deathless.class, 1);
    long now = System.currentTimeMillis();
    TragoulLastRites.DEATH_SAVE.activate(bench.player, now, 100_000L);

    BrewTestKit.drink(bench, life());

    assertThat((double) TragoulLastRites.DEATH_SAVE.remaining(bench.player, now)).isCloseTo(85_000D, within(500D));
  }

  @Test
  void theTopLevelCutsThirtyFivePercent() {
    bench.ability("brewing", "tragoul", AbilitySlot.SECOND, 3);
    bench.upgrade("tragoul", Deathless.class, 1);
    long now = System.currentTimeMillis();
    TragoulLastRites.DEATH_SAVE.activate(bench.player, now, 100_000L);

    BrewTestKit.drink(bench, life());

    assertThat((double) TragoulLastRites.DEATH_SAVE.remaining(bench.player, now)).isCloseTo(65_000D, within(500D));
  }

  @Test
  void anotherBrewLeavesTheWait() {
    bench.ability("brewing", "tragoul", AbilitySlot.SECOND, 3);
    bench.upgrade("tragoul", Deathless.class, 1);
    long now = System.currentTimeMillis();
    TragoulLastRites.DEATH_SAVE.activate(bench.player, now, 100_000L);

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    assertThat((double) TragoulLastRites.DEATH_SAVE.remaining(bench.player, now)).isCloseTo(100_000D, within(500D));
  }

  @Test
  void itNamesLastRitesAsWhatItNeeds() {
    bench.ability("brewing", "tragoul", AbilitySlot.SECOND, 1);

    assertThat(bench.handler("brewing", "tragoul", AbilitySlot.SECOND, LifeTincture.class).getRequired())
        .contains(TragoulLastRites.ID);
  }

  private ItemRef life() {
    return BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, EffectInstance.of(Id.minecraft("health_boost"), 1200, 0));
  }
}
