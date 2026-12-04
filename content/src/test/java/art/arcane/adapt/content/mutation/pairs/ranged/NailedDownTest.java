package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.RangedPinningShot;
import art.arcane.adapt.content.adaptation.ranged.upgraded.HuntersWeb;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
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

/** Ranged leading Architect, second ability: Nailed Down roots a pinned creature against your own wall. */
class NailedDownTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillArchitect.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPinnedCreatureAgainstYourWallIsNailed() {
    bench.ability("ranged", "architect", AbilitySlot.SECOND, 1);
    place(new BlockPos(0, SignatureBench.Y, 9));
    pin();

    archery.hit(archery.loose(), zombie, 3D);
    bench.advance(2);

    assertThat(zombie.modifier(Attributes.MOVEMENT_SPEED, nailKey())).isNotNull();
  }

  @Test
  void withoutHuntersWebNothingOfYoursPinsSoItNamesPinningShotAndNailsNothing() {
    bench.ability("ranged", "architect", AbilitySlot.SECOND, 3);
    place(new BlockPos(0, SignatureBench.Y, 9));
    AdaptAttributeService.get().applyTimed(zombie, RangedPinningShot.ID.toString(), "pin", Attributes.MOVEMENT_SPEED,
        -0.3D, AttributeOperation.ADD_MULTIPLIED_TOTAL, 60L);

    archery.hit(archery.loose(), zombie, 3D);
    bench.advance(2);

    assertThat(bench.handler("ranged", "architect", AbilitySlot.SECOND, NailedDown.class).getRequired())
        .containsExactly(RangedPinningShot.ID);
    assertThat(zombie.modifier(Attributes.MOVEMENT_SPEED, nailKey())).isNull();
  }

  @Test
  void anUnpinnedCreatureIsNotNailed() {
    bench.ability("ranged", "architect", AbilitySlot.SECOND, 3);
    place(new BlockPos(0, SignatureBench.Y, 9));

    archery.hit(archery.loose(), zombie, 3D);
    bench.advance(2);

    assertThat(zombie.modifier(Attributes.MOVEMENT_SPEED, nailKey())).isNull();
  }

  @Test
  void aWallYouDidNotPlaceNailsNothing() {
    bench.ability("ranged", "architect", AbilitySlot.SECOND, 3);
    bench.world.set(new BlockPos(0, SignatureBench.Y, 9), FakeBlockState.of("stone"));
    pin();

    archery.hit(archery.loose(), zombie, 3D);
    bench.advance(2);

    assertThat(zombie.modifier(Attributes.MOVEMENT_SPEED, nailKey())).isNull();
  }

  private void pin() {
    bench.upgrade("ranged", HuntersWeb.class, 1);
    AdaptAttributeService.get().applyTimed(zombie, RangedPinningShot.ID.toString(), "pin", Attributes.MOVEMENT_SPEED,
        -0.3D, AttributeOperation.ADD_MULTIPLIED_TOTAL, 60L);
  }

  private Id nailKey() {
    NailedDown nailed = bench.handler("ranged", "architect", AbilitySlot.SECOND, NailedDown.class);
    return AdaptAttributeService.get().modifierKey(nailed.getId().toString(), "nailed");
  }

  private void place(BlockPos pos) {
    bench.world.set(pos, FakeBlockState.of("stone"));
    bench.adapt.post(new BlockPlaceEvent(bench.player, bench.world.blockAt(pos), FakeBlockState.of("air"), null,
        new FakeItem(Id.minecraft("stone"), 1), Hand.MAIN_HAND));
  }
}
