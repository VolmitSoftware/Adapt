package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.item.ItemRef;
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

/** Brewing leading Architect, third ability: Hasted Wand widens wand fills under your own Haste brew. */
class HastedWandTest {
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
  void underYourHasteAFillPlacesFourBlocksPastTheWandAndBurnsHaste() {
    bench.ability("brewing", "architect", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "architect", AbilitySlot.THIRD, HastedWand.class);
    wandAndHaste();

    placeOnFloor();
    bench.advance(40);

    assertThat(raised()).isEqualTo(4);
    assertThat(bench.player.effect(BrewTestKit.HASTE).durationTicks()).isEqualTo(1140);
  }

  @Test
  void theTopLevelPlacesTwelve() {
    bench.ability("brewing", "architect", AbilitySlot.THIRD, 3);
    wandAndHaste();

    placeOnFloor();
    bench.advance(60);

    assertThat(raised()).isEqualTo(12);
  }

  @Test
  void hasteYouDidNotBrewWidensNothing() {
    bench.ability("brewing", "architect", AbilitySlot.THIRD, 3);
    bench.player.addEffect(EffectInstance.of(BrewTestKit.HASTE, 1200, 0));

    placeOnFloor();
    bench.advance(40);

    assertThat(raised()).isZero();
  }

  private void wandAndHaste() {
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR,
        EffectInstance.of(BrewTestKit.HASTE, 1200, 0)));
    bench.player.addEffect(EffectInstance.of(BrewTestKit.HASTE, 1200, 0));
  }

  private void placeOnFloor() {
    for (int x = 0; x <= 8; x++) {
      for (int z = 0; z <= 8; z++) {
        bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }
    ItemRef stone = new FakeItem(Id.minecraft("stone"), 64);
    bench.player.inventory().setItem(0, stone);
    bench.player.inventory().setHeldSlot(0);
    bench.player.setSneaking(true);
    BlockRef block = bench.world.set(4, SignatureBench.Y, 4, "stone").blockAt(4, SignatureBench.Y, 4);
    bench.adapt.post(new BlockPlaceEvent(bench.player, block, FakeBlockState.of("air"), block.relative(BlockFace.DOWN),
        stone, Hand.MAIN_HAND));
  }

  private int raised() {
    int raised = 0;
    for (int x = 0; x <= 8; x++) {
      for (int z = 0; z <= 8; z++) {
        if ((x != 4 || z != 4) && bench.world.blockAt(x, SignatureBench.Y, z).type().equals(Id.minecraft("stone"))) {
          raised++;
        }
      }
    }
    return raised;
  }
}
