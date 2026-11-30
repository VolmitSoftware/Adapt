package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.SeismicThrow;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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

/** Chronos leading Unarmed, second ability: an Instant Recall takes the grappled mob back with you. */
class RecallGripTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private RecallKitBench recall;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillUnarmed.class));
    recall = new RecallKitBench(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theGrappledMobComesBackToTheMark() {
    bench.ability("chronos", "unarmed", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("chronos", "unarmed", AbilitySlot.SECOND, RecallGrip.class)).isNotNull();
    FakeLiving zombie = grabbedAt(11.5D, MutationKit.zombie(bench.world, 11.5D, SignatureBench.Y, 0.5D));

    recall.recall();

    assertThat(bench.player.location().x()).isEqualTo(0.5D);
    assertThat(zombie.location().distance(bench.player.location())).isLessThan(2D);
  }

  @Test
  void aMobTooBigForTheLevelStaysBehind() {
    bench.ability("chronos", "unarmed", AbilitySlot.SECOND, 1);
    FakeLiving giant = grabbedAt(11.5D, bench.world.add(new Giant(new Loc(bench.world, 11.5D, SignatureBench.Y, 0.5D))));

    recall.recall();

    assertThat(giant.location().x()).isEqualTo(11.5D);
  }

  @Test
  void theTopLevelCarriesTheBigMobToo() {
    bench.ability("chronos", "unarmed", AbilitySlot.SECOND, 3);
    FakeLiving giant = grabbedAt(11.5D, bench.world.add(new Giant(new Loc(bench.world, 11.5D, SignatureBench.Y, 0.5D))));

    recall.recall();

    assertThat(bench.player.location().x()).isEqualTo(0.5D);
    assertThat(giant.location().distance(bench.player.location())).isLessThan(2D);
  }

  private FakeLiving grabbedAt(double x, FakeLiving mob) {
    bench.upgrade("unarmed", SeismicThrow.class, 1);
    recall.mark();
    recall.walkTo(x - 1D, 0.5D);
    bench.player.holding(new FakeItem(RecallKitBench.CLOCK, 4));
    bench.player.setSneaking(true);
    bench.kit.hit(bench.player, mob, 1D, false);
    return mob;
  }

  private static final class Giant extends FakeLiving {
    private Giant(Loc at) {
      super(Id.minecraft("ravager"), at);
      trait(EntityTrait.ENEMY);
      trait(EntityTrait.MONSTER);
    }

    @Override
    public double height() {
      return 2.9D;
    }
  }
}
