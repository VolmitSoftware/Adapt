package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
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
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** A player standing in a field with Accelerate sees the crops round them grow every second, each with its own dial. */
class ChronosAccelerateFieldTest {
  private static final int FIELD = 5;
  private static final int Y = 61;

  @TempDir
  Path data;
  private TestPlatform platform;
  private TestAdapt adapt;
  private FakeWorld world;
  private FakePlayer player;
  private ChronosAura aura;
  private AdaptPlayer profile;
  private final List<AdaptEffectEvent> dials = new CopyOnWriteArrayList<>();

  @BeforeEach
  void start() throws Exception {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Farmer", 0.5D, Y, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class));
    profile = adapt.join(player);
    ChronosAccelerate accelerate = (ChronosAccelerate) adapt.core().getAdaptServer().getSkillRegistry()
        .getAdaptation(ChronosAccelerate.ID);
    profile.getData().getSkillLine("chronos").setAdaptation(accelerate, 1);
    Field field = ChronosAccelerate.class.getDeclaredField("aura");
    field.setAccessible(true);
    aura = (ChronosAura) field.get(accelerate);
    adapt.bus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.CUE && ChronosCues.AURA.equals(event.cue())) {
        dials.add(event);
      }
    });
    for (int x = -FIELD; x <= FIELD; x++) {
      for (int z = -FIELD; z <= FIELD; z++) {
        world.set(x, Y - 1, z, "farmland");
        world.set(new BlockPos(x, Y, z), FakeBlockState.of("wheat").with("age", "0"));
      }
    }
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void tenSecondsInAFieldGrowCropsEverySecondWithADialOnEach() throws Exception {
    Method prepare = ChronosAura.class.getDeclaredMethod("prepareAcceleration", PlayerRef.class, long.class,
        AtomicInteger.class);
    prepare.setAccessible(true);
    long start = System.currentTimeMillis() + 3_600_000L;
    int quietSeconds = 0;
    int before = 0;
    for (int second = 0; second < 10; second++) {
      prepare.invoke(aura, player, start + second * 1000L, new AtomicInteger(8192));
      platform.scheduler().advance(1);
      int grown = stagesGrown();
      if (grown == before) {
        quietSeconds++;
      }
      before = grown;
    }

    assertThat(before).isGreaterThanOrEqualTo(12);
    assertThat(quietSeconds).isLessThanOrEqualTo(3);
    assertThat(dials).hasSize(before);
    assertThat(dials).allSatisfy((AdaptEffectEvent dial) -> assertThat(dial.location().y()).isEqualTo(Y + 0.9D));
  }

  /** Standing a minute in a field pays about what the old, slower aura paid: roughly 0.1 to 0.2 XP a second. */
  @Test
  void aMinuteInAFieldPaysNoMoreXpThanTheSlowAuraDid() throws Exception {
    Method prepare = ChronosAura.class.getDeclaredMethod("prepareAcceleration", PlayerRef.class, long.class,
        AtomicInteger.class);
    prepare.setAccessible(true);
    PlayerSkillLine line = profile.getData().getSkillLine("chronos");
    double before = line.getXp() + line.getPooledXp();
    long start = System.currentTimeMillis() + 3_600_000L;
    for (int second = 0; second < 60; second++) {
      prepare.invoke(aura, player, start + second * 1000L, new AtomicInteger(8192));
      platform.scheduler().advance(1);
    }
    platform.scheduler().advance(40);

    double earned = line.getXp() + line.getPooledXp() - before;
    assertThat(stagesGrown()).isGreaterThanOrEqualTo(90);
    assertThat(earned).isPositive().isLessThanOrEqualTo(15D);
  }

  private int stagesGrown() {
    int stages = 0;
    for (int x = -FIELD; x <= FIELD; x++) {
      for (int z = -FIELD; z <= FIELD; z++) {
        stages += world.blockAt(x, Y, z).state().age();
      }
    }
    return stages;
  }
}
