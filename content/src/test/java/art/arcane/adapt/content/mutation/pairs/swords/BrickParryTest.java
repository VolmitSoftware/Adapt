package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Architect, second ability: Brick Parry takes a swing on a freshly placed block. */
class BrickParryTest {
  @TempDir
  Path data;

  private RiposteBench swords;

  @BeforeEach
  void start() {
    swords = new RiposteBench(data, SkillArchitect.class, "architect", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aBlockPlacedInTheSwingTakesItAndArmsTheRiposte() {
    swords.ability(1);
    assertThat(swords.handler(BrickParry.class)).isNotNull();
    swords.riposteWindow();
    place(0, 61, 1);

    EntityDamageByEntityEvent swing = swords.struckBy(swords.zombie, 5D);

    assertThat(swing.isCancelled()).isTrue();
    assertThat(SwordsKit.riposteArmed(swords.bench.player)).isTrue();
  }

  @Test
  void aBlockOffToTheSideTakesNothing() {
    swords.ability(3);
    swords.riposteWindow();
    place(5, 61, 5);

    assertThat(swords.struckBy(swords.zombie, 5D).isCancelled()).isFalse();
  }

  @Test
  void aPlayerWhoHasNotLearnedItTakesTheSwing() {
    swords.ability(0);
    place(0, 61, 1);

    assertThat(swords.struckBy(swords.zombie, 5D).isCancelled()).isFalse();
  }

  private void place(int x, int y, int z) {
    swords.bench.world.set(x, y, z, "bricks");
    swords.bench.adapt.post(new BlockPlaceEvent(swords.bench.player, swords.bench.world.blockAt(x, y, z),
        FakeBlockState.of("air"), null, FakeItem.of("bricks"), Hand.MAIN_HAND));
  }
}
