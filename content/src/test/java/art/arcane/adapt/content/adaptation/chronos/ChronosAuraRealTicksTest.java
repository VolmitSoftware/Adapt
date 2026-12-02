package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeFurnace;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ChronosAuraRealTicksTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakeWorld world;
  private FakePlayer player;
  private ChronosAura aura;

  @BeforeEach
  void start() throws Exception {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Keeper", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class));
    adapt.join(player);
    ChronosAccelerate accelerate = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("chronos")
        .getAdaptations().stream().filter(ChronosAccelerate.class::isInstance).map(ChronosAccelerate.class::cast)
        .findFirst().orElseThrow();
    Field field = ChronosAccelerate.class.getDeclaredField("aura");
    field.setAccessible(true);
    aura = (ChronosAura) field.get(accelerate);
    AdaptPorts.install(TimePort.class, new TimePort() {
      @Override
      public boolean blocksAvailable() {
        return true;
      }

      @Override
      public boolean accelerate(BlockRef block, double factor, int ticks) {
        return true;
      }
    });
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(TimePort.class);
    adapt.close();
  }

  @Test
  void aTickingBlockThatDoesNoWorkPaysNothing() throws Exception {
    world.set(3, 61, 0, "hopper");
    world.set(4, 61, 0, "grass_block");

    assertThat(accelerateReal(world.blockAt(3, 61, 0))).isFalse();
    assertThat(accelerateReal(world.blockAt(4, 61, 0))).isFalse();
  }

  @Test
  void anIdleFurnacePaysNothingAndACookingOnePays() throws Exception {
    world.set(3, 61, 0, "furnace");
    BlockRef block = world.blockAt(3, 61, 0);
    FakeFurnace furnace = (FakeFurnace) block.furnace().orElseThrow();

    assertThat(accelerateReal(block)).isFalse();

    furnace.setBurnTime(200);
    furnace.setSmelting(FakeItem.of("iron_ore"));
    furnace.setCookTimeTotal(200);
    furnace.setCookTime(20);

    assertThat(accelerateReal(block)).isTrue();
  }

  private boolean accelerateReal(BlockRef block) throws Exception {
    Method method = ChronosAura.class.getDeclaredMethod("accelerateReal", PlayerRef.class, BlockRef.class, Id.class,
        int.class);
    method.setAccessible(true);
    return (boolean) method.invoke(aura, player, block, block.type(), 5);
  }
}
