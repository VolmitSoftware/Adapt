package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityInsideBlockEvent;
import art.arcane.adapt.platform.value.BlockPos;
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

/** Herbalism leading Hunter, second ability: Thorn Hedge makes your berry bushes sting and slow mobs twice. */
class ThornHedgeTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillHunter.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMobInABushYouPlantedIsHurtAndSlowed() {
    bench.ability("herbalism", "hunter", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("herbalism", "hunter", AbilitySlot.SECOND, ThornHedge.class)).isNotNull();
    BlockRef bush = plant();
    HerbalismG1Mob zombie = HerbalismG1Mob.monster(bench.platform, Id.minecraft("zombie"), 2.5D, 2.5D);

    bench.adapt.post(new EntityInsideBlockEvent(zombie, bush));

    assertThat(zombie.health()).isEqualTo(19D);
    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void aBushStingsOneMobOnlyEveryHalfSecond() {
    bench.ability("herbalism", "hunter", AbilitySlot.SECOND, 3);
    BlockRef bush = plant();
    HerbalismG1Mob zombie = HerbalismG1Mob.monster(bench.platform, Id.minecraft("zombie"), 2.5D, 2.5D);

    bench.adapt.post(new EntityInsideBlockEvent(zombie, bush));
    bench.adapt.post(new EntityInsideBlockEvent(zombie, bush));

    assertThat(zombie.health()).isEqualTo(19D);
  }

  @Test
  void aWildBushDoesNothingExtra() {
    bench.ability("herbalism", "hunter", AbilitySlot.SECOND, 3);
    bench.world.set(new BlockPos(2, 61, 2), FakeBlockState.of("sweet_berry_bush"));
    HerbalismG1Mob zombie = HerbalismG1Mob.monster(bench.platform, Id.minecraft("zombie"), 2.5D, 2.5D);

    bench.adapt.post(new EntityInsideBlockEvent(zombie, bench.world.blockAt(2, 61, 2)));

    assertThat(zombie.health()).isEqualTo(20D);
  }

  private BlockRef plant() {
    bench.world.set(new BlockPos(2, 61, 2), FakeBlockState.of("sweet_berry_bush"));
    BlockRef bush = bench.world.blockAt(2, 61, 2);
    bench.adapt.post(new BlockPlaceEvent(bench.player, bush, FakeBlockState.of("air"), bush.relative(0, -1, 0),
        new FakeItem(Id.minecraft("sweet_berries"), 1), Hand.MAIN_HAND));
    return bush;
  }
}
