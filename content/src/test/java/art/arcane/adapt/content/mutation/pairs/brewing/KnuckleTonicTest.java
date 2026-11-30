package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EffectInstance;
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

/** Brewing leading Unarmed, first ability: Knuckle Tonic coats your fists with your drink. */
class KnuckleTonicTest {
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
  void aPoisonDrinkPoisonsTheNextThreePunchedMobs() {
    bench.ability("brewing", "unarmed", AbilitySlot.FIRST, 1);
    bench.handler("brewing", "unarmed", AbilitySlot.FIRST, KnuckleTonic.class);
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "poison"));
    FakeLiving first = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    for (int hit = 0; hit < 3; hit++) {
      bench.kit.hit(bench.player, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 1.5D + hit), 2D, false);
    }
    bench.kit.hit(bench.player, first, 2D, false);

    assertThat(first.effect(BrewTestKit.POISON)).isNull();
  }

  @Test
  void theCoatGivesThreeSecondsOfTheEffect() {
    bench.ability("brewing", "unarmed", AbilitySlot.FIRST, 1);
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "poison"));
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(zombie.effect(BrewTestKit.POISON)).isEqualTo(EffectInstance.of(BrewTestKit.POISON, 60, 0));
  }

  @Test
  void aSwordHitPassesNothing() {
    bench.ability("brewing", "unarmed", AbilitySlot.FIRST, 3);
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "poison"));
    bench.player.holding(FakeItem.of("iron_sword"));
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(zombie.effect(BrewTestKit.POISON)).isNull();
  }
}
