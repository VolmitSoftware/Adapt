package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Unarmed leading Chronos, second ability: Hung Throw holds a thrown creature at the top of its arc. */
class HungThrowTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillChronos.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aThrownCreatureHangsAtTheTopOfItsArcForASecondAtTheFirstLevel() {
    bench.ability("unarmed", "chronos", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("unarmed", "chronos", AbilitySlot.SECOND, HungThrow.class)).isNotNull();

    throwToTheTop();

    assertThat(zombie.hasGravity()).isFalse();
    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);
    bench.advance(20);
    assertThat(zombie.hasGravity()).isTrue();
  }

  @Test
  void theTopLevelHoldsItForTwoSeconds() {
    bench.ability("unarmed", "chronos", AbilitySlot.SECOND, 3);

    throwToTheTop();
    bench.advance(30);

    assertThat(zombie.hasGravity()).isFalse();
    bench.advance(10);
    assertThat(zombie.hasGravity()).isTrue();
  }

  @Test
  void aCreatureSavedMidHangGetsItsGravityBackWhenItLoads() {
    bench.ability("unarmed", "chronos", AbilitySlot.SECOND, 3);

    throwToTheTop();
    assertThat(zombie.hasGravity()).isFalse();
    bench.adapt.post(new ChunkEntitiesEvent(bench.world, new ChunkPos(0, 0), ChunkEntitiesEvent.Phase.LOAD, List.of(zombie)));

    assertThat(zombie.hasGravity()).isTrue();
  }

  @Test
  void aThrownPlayerKeepsItsGravity() {
    bench.ability("unarmed", "chronos", AbilitySlot.SECOND, 3);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);

    moves.hurl(rival);
    moves.fly(rival, new Vec3(0D, 0.4D, 0.8D), false);
    moves.fly(rival, new Vec3(0D, -0.05D, 0.8D), false);

    assertThat(rival.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(rival.hasGravity()).isTrue();
  }

  @Test
  void aCreatureThatWasNotThrownNeverHangs() {
    bench.ability("unarmed", "chronos", AbilitySlot.SECOND, 3);
    bench.kit.hit(bench.player, zombie, 1D, false);

    moves.fly(zombie, new Vec3(0D, 0.4D, 0D), false);
    moves.fly(zombie, new Vec3(0D, -0.1D, 0D), false);

    assertThat(zombie.hasGravity()).isTrue();
  }

  @Test
  void theShellCueLastsTheHoldPlusTheShardFallAndPlainViewersKeepTheRingForTheWholeHold() {
    bench.ability("unarmed", "chronos", AbilitySlot.SECOND, 1);
    try (UnarmedCueSpy spy = new UnarmedCueSpy(); MockedStatic<Looks> looks = mockStatic(Looks.class, CALLS_REAL_METHODS)) {
      throwToTheTop();

      assertThat(spy.named("hung")).singleElement().satisfies((UnarmedCueSpy.Sent hung) -> {
        assertThat(hung.args().integer("hold", 0)).isEqualTo(20);
        assertThat(hung.args().integer("ticks", 0)).isEqualTo(28);
        assertThat(hung.args().number("height", 0D)).isEqualTo(zombie.height());
      });
      looks.verify(() -> Looks.waveRig(any(), any(), anyDouble(), anyDouble(), eq(20), any(), any(), any()));
    }
  }

  private void throwToTheTop() {
    moves.hurl(zombie);
    moves.fly(zombie, new Vec3(0D, 0.4D, 0.8D), false);
    moves.fly(zombie, new Vec3(0D, -0.05D, 0.8D), false);
  }
}
