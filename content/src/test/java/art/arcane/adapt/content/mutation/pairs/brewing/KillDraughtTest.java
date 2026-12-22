package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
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

/** Brewing leading Swords, third ability: Kill Draught stretches your running brews on sword kills. */
class KillDraughtTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillSwords.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aSwordKillStretchesTheBrewYouDrank() {
    bench.ability("brewing", "swords", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "swords", AbilitySlot.THIRD, KillDraught.class);
    drinkSwiftness();
    bench.player.holding(FakeItem.of("iron_sword"));

    kill();

    assertThat(bench.player.effect(BrewTestKit.SPEED).durationTicks()).isEqualTo(3700);
  }

  @Test
  void theTopLevelAddsFifteenSeconds() {
    bench.ability("brewing", "swords", AbilitySlot.THIRD, 3);
    drinkSwiftness();
    bench.player.holding(FakeItem.of("iron_sword"));

    kill();

    assertThat(bench.player.effect(BrewTestKit.SPEED).durationTicks()).isEqualTo(3900);
  }

  @Test
  void anEffectYouDidNotBrewStaysAsItIs() {
    bench.ability("brewing", "swords", AbilitySlot.THIRD, 3);
    bench.player.addEffect(EffectInstance.of(BrewTestKit.STRENGTH, 600, 0));
    bench.player.holding(FakeItem.of("iron_sword"));

    kill();

    assertThat(bench.player.effect(BrewTestKit.STRENGTH).durationTicks()).isEqualTo(600);
  }

  private void drinkSwiftness() {
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));
    bench.player.addEffect(EffectInstance.of(BrewTestKit.SPEED, 3600, 0));
  }

  private void kill() {
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);
    bench.adapt.post(new EntityDeathEvent(zombie, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        List.of(), 0));
  }
}
