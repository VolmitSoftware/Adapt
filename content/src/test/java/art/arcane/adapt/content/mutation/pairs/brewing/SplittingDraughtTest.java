package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillBrewing;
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

/** Brewing leading Axes, first ability: Splitting Draught adds Sunder stacks to axe hits. */
class SplittingDraughtTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillAxes.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private FakeLiving armored(double x) {
    FakeLiving zombie = MutationKit.zombie(bench.world, x, SignatureBench.Y, 0.5D);
    zombie.setAttributeBase(Attributes.ARMOR, 10D);
    return zombie;
  }

  @Test
  void afterYourStrengthBrewAnAxeHitShredsArmor() {
    bench.ability("brewing", "axes", AbilitySlot.FIRST, 1);
    bench.handler("brewing", "axes", AbilitySlot.FIRST, SplittingDraught.class);
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "strength"));
    bench.player.holding(FakeItem.of("iron_axe"));
    FakeLiving zombie = armored(1.5D);

    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isLessThan(10D);
  }

  @Test
  void aSwordHitShredsNothing() {
    bench.ability("brewing", "axes", AbilitySlot.FIRST, 3);
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "strength"));
    bench.player.holding(FakeItem.of("iron_sword"));
    FakeLiving zombie = armored(1.5D);

    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(10D);
  }

  @Test
  void anotherBrewDoesNotSplit() {
    bench.ability("brewing", "axes", AbilitySlot.FIRST, 3);
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));
    bench.player.holding(FakeItem.of("iron_axe"));
    FakeLiving zombie = armored(1.5D);

    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(10D);
  }
}
