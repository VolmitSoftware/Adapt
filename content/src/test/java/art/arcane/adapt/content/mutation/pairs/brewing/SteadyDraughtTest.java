package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Architect, second ability: Steady Draught gives Steady Hands' grace on a drink while building. */
class SteadyDraughtTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillArchitect.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private BlockRef place(int x, int y, int z, String type) {
    BlockRef block = bench.world.set(x, y, z, type).blockAt(x, y, z);
    bench.adapt.post(new BlockPlaceEvent(bench.player, block, FakeBlockState.of("air"), block.relative(BlockFace.DOWN),
        FakeItem.of(type), Hand.MAIN_HAND));
    return block;
  }

  @Test
  void drinkingYourBrewRightAfterPlacingBracesYouAgainstKnockback() {
    bench.ability("brewing", "architect", AbilitySlot.SECOND, 1);
    bench.handler("brewing", "architect", AbilitySlot.SECOND, SteadyDraught.class);
    place(2, SignatureBench.Y, 2, "stone");
    double before = bench.player.attributeValue(Id.minecraft("knockback_resistance"));

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    assertThat(bench.player.attributeValue(Id.minecraft("knockback_resistance"))).isGreaterThan(before);
  }

  @Test
  void theGraceEndsWithItsShareOfThePotion() {
    bench.ability("brewing", "architect", AbilitySlot.SECOND, 1);
    place(2, SignatureBench.Y, 2, "stone");
    double before = bench.player.attributeValue(Id.minecraft("knockback_resistance"));

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));
    bench.advance(901);

    assertThat(bench.player.attributeValue(Id.minecraft("knockback_resistance"))).isEqualTo(before);
  }

  @Test
  void drinkingWithoutBuildingGivesNoGrace() {
    bench.ability("brewing", "architect", AbilitySlot.SECOND, 3);
    double before = bench.player.attributeValue(Id.minecraft("knockback_resistance"));

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    assertThat(bench.player.attributeValue(Id.minecraft("knockback_resistance"))).isEqualTo(before);
  }
}
