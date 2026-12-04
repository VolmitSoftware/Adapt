package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.testkit.XpPaid;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Turning the same block over and over pays its rotation XP and counts toward the milestones once. */
class ArchitectSmartShapeXpTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private ArchitectSmartShape smartShape;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Builder", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillArchitect.class));
    profile = adapt.join(player);
    smartShape = (ArchitectSmartShape) adapt.core().getAdaptServer().getSkillRegistry()
        .getAdaptation(ArchitectSmartShape.ID);
    profile.getData().getSkillLine("architect").setAdaptation(smartShape, 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void rotatingOneSignAgainPaysNothingMore() throws Exception {
    platform.world().set(new BlockPos(2, 61, 0), new FakeBlockState(Id.minecraft("oak_sign"), Map.of("rotation", "0")));
    BlockRef sign = platform.world().blockAt(2, 61, 0);

    assertThat(rotate(sign)).isTrue();
    double first = XpPaid.by(profile, smartShape);
    assertThat(rotate(sign)).isTrue();

    assertThat(first).isPositive();
    assertThat(XpPaid.by(profile, smartShape)).isEqualTo(first);
    assertThat(profile.getData().getStat("architect.smart-shape.rotations")).isEqualTo(1D);
  }

  @Test
  void masterworkedTurnTurnsTheRunAndPaysOnce() throws Exception {
    for (int x = 2; x <= 4; x++) {
      platform.world().set(new BlockPos(x, 61, 0), new FakeBlockState(Id.minecraft("oak_sign"), Map.of("rotation", "0")));
    }
    platform.world().set(new BlockPos(5, 61, 0), new FakeBlockState(Id.minecraft("oak_sign"), Map.of("rotation", "4")));
    profile.getData().addMasterwork(SkillArchitect.ID);

    assertThat(rotate(platform.world().blockAt(2, 61, 0))).isTrue();

    for (int x = 2; x <= 4; x++) {
      assertThat(platform.world().blockAt(x, 61, 0).state().property("rotation")).isEqualTo("1");
    }
    assertThat(platform.world().blockAt(5, 61, 0).state().property("rotation")).isEqualTo("4");
    assertThat(profile.getData().getStat("architect.smart-shape.rotations")).isEqualTo(1D);
  }

  @Test
  void unmasterworkedTurnTurnsOneBlock() throws Exception {
    platform.world().set(new BlockPos(2, 61, 0), new FakeBlockState(Id.minecraft("oak_sign"), Map.of("rotation", "0")));
    platform.world().set(new BlockPos(3, 61, 0), new FakeBlockState(Id.minecraft("oak_sign"), Map.of("rotation", "0")));

    assertThat(rotate(platform.world().blockAt(2, 61, 0))).isTrue();

    assertThat(platform.world().blockAt(3, 61, 0).state().property("rotation")).isEqualTo("0");
  }

  private boolean rotate(BlockRef target) throws ReflectiveOperationException {
    Method rotate = ArchitectSmartShape.class.getDeclaredMethod("rotate", PlayerRef.class, BlockRef.class);
    rotate.setAccessible(true);
    return (boolean) rotate.invoke(smartShape, player, target);
  }
}
