package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.viewer.ViewerHost;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PickaxeGlowMinerTest {
  private static final Id LIGHT = Id.minecraft("light");

  @TempDir
  Path data;

  @Test
  void brightnessRisesWithOreRarity() {
    PickaxeGlowMiner.Config config = new PickaxeGlowMiner.Config();
    for (String ore : List.of("coal_ore", "deepslate_coal_ore", "copper_ore", "deepslate_copper_ore", "nether_quartz_ore")) {
      assertThat(PickaxeGlowMiner.tier(Id.minecraft(ore), false)).as(ore).isEqualTo(PickaxeGlowMiner.Tier.DIM);
    }
    for (String ore : List.of("iron_ore", "deepslate_iron_ore", "redstone_ore", "deepslate_redstone_ore", "lapis_ore",
        "deepslate_lapis_ore")) {
      assertThat(PickaxeGlowMiner.tier(Id.minecraft(ore), false)).as(ore).isEqualTo(PickaxeGlowMiner.Tier.MEDIUM);
    }
    for (String ore : List.of("gold_ore", "deepslate_gold_ore", "nether_gold_ore")) {
      assertThat(PickaxeGlowMiner.tier(Id.minecraft(ore), false)).as(ore).isEqualTo(PickaxeGlowMiner.Tier.BRIGHT);
    }
    for (String ore : List.of("diamond_ore", "deepslate_diamond_ore", "emerald_ore", "deepslate_emerald_ore", "ancient_debris")) {
      assertThat(PickaxeGlowMiner.tier(Id.minecraft(ore), false)).as(ore).isEqualTo(PickaxeGlowMiner.Tier.BRILLIANT);
    }
    assertThat(PickaxeGlowMiner.tier(Id.minecraft("stone"), false)).isNull();
    assertThat(PickaxeGlowMiner.tier(Id.minecraft("raw_iron_block"), false)).isNull();
    assertThat(PickaxeGlowMiner.tier(Id.parse("mod:tin_ore"), true)).isEqualTo(PickaxeGlowMiner.Tier.DIM);
    assertThat(PickaxeGlowMiner.tier(Id.parse("mod:silver_ore"), true)).isEqualTo(PickaxeGlowMiner.Tier.MEDIUM);
    assertThat(PickaxeGlowMiner.tier(Id.parse("mod:platinum_ore"), true)).isEqualTo(PickaxeGlowMiner.Tier.BRIGHT);
    assertThat(PickaxeGlowMiner.tier(Id.parse("mod:deep_diamond_ore"), true)).isEqualTo(PickaxeGlowMiner.Tier.BRILLIANT);
    assertThat(PickaxeGlowMiner.tier(Id.parse("mod:silver_ore"), false)).isNull();

    List<Integer> levels = new ArrayList<>();
    for (PickaxeGlowMiner.Tier tier : PickaxeGlowMiner.Tier.values()) {
      levels.add(tier.light(config));
    }
    assertThat(levels).isSorted().doesNotHaveDuplicates().allMatch((Integer level) -> level > 0 && level <= 15);
  }

  @Test
  void rangeGrowsWithPickaxesLevelUpToTheCap() {
    PickaxeGlowMiner.Config config = new PickaxeGlowMiner.Config();

    assertThat(PickaxeGlowMiner.range(0, config)).isEqualTo(4);
    assertThat(PickaxeGlowMiner.range(25, config)).isEqualTo(7);
    assertThat(PickaxeGlowMiner.range(50, config)).isEqualTo(10);
    assertThat(PickaxeGlowMiner.range(500, config)).isEqualTo(12);
    config.rangeMax = 1000;
    assertThat(PickaxeGlowMiner.range(5000, config)).isEqualTo(24);
  }

  @Test
  void sweepReadsNoMoreThanItsBudgetPerTick() {
    FakeWorld world = new FakeWorld("budget");
    world.set(3, 64, 0, "diamond_ore");
    GlowMinerField field = new GlowMinerField();
    RecordingLights lights = new RecordingLights();
    int[] reads = {0};
    GlowMinerField.Blocks blocks = (int x, int y, int z) -> {
      reads[0]++;
      return world.blockAt(x, y, z).state();
    };

    field.request(world, 0, 64, 0, 8, -64, 320);
    int ticks = 0;
    while (field.sweeping()) {
      int before = reads[0];
      int reported = field.step(100, blocks, PickaxeGlowMinerTest::light, lights, 64);
      assertThat(reads[0] - before).isEqualTo(reported).isLessThanOrEqualTo(100);
      ticks++;
    }

    assertThat(ticks).isGreaterThan(10);
    assertThat(lights.shown).containsKey(new BlockPos(2, 64, 0)).hasSize(6);
    field.request(world, 0, 64, 0, 8, -64, 320);
    assertThat(field.sweeping()).as("standing still does not rescan").isFalse();
    assertThat(field.step(100, blocks, PickaxeGlowMinerTest::light, lights, 64)).isZero();
  }

  @Test
  void sweepLightsBrightestSpotsFirstWithinTheCap() {
    FakeWorld world = new FakeWorld("cap");
    world.set(2, 64, 0, "coal_ore");
    world.set(-2, 64, 0, "diamond_ore");
    GlowMinerField field = new GlowMinerField();
    RecordingLights lights = new RecordingLights();

    field.request(world, 0, 64, 0, 4, -64, 320);
    field.step(100_000, (int x, int y, int z) -> world.blockAt(x, y, z).state(), PickaxeGlowMinerTest::light, lights, 6);

    assertThat(lights.shown).hasSize(6).allSatisfy((BlockPos pos, Integer level) -> assertThat(level).isEqualTo(15));
    assertThat(lights.shown).containsKey(new BlockPos(-1, 64, 0));
  }

  @Test
  void aLitSpotIsLitAgainAfterABlockPlacedThereIsBroken() {
    FakeWorld world = new FakeWorld("relight");
    world.set(2, 64, 0, "diamond_ore");
    GlowMinerField field = new GlowMinerField();
    RecordingLights lights = new RecordingLights();
    GlowMinerField.Blocks blocks = (int x, int y, int z) -> world.blockAt(x, y, z).state();
    field.request(world, 0, 64, 0, 4, -64, 320);
    field.step(100_000, blocks, PickaxeGlowMinerTest::light, lights, 64);
    assertThat(lights.shown).containsKey(new BlockPos(1, 64, 0));
    lights.shown.remove(new BlockPos(1, 64, 0));

    field.touch(world, 1, 64, 0);
    field.request(world, 0, 64, 0, 4, -64, 320);
    field.step(100_000, blocks, PickaxeGlowMinerTest::light, lights, 64);

    assertThat(lights.shown).containsKey(new BlockPos(1, 64, 0));
  }

  @Test
  void lightsNeedAGoldenHelmetAndRevertWhenItComesOff() {
    RecordingViewers recording = new RecordingViewers();
    TestPlatform platform = TestPlatform.builder(data).viewers(recording.host()).build();
    FakeWorld world = platform.world();
    world.set(2, 61, 0, "diamond_ore");
    FakePlayer player = platform.player("GlowMinerWearer", 0.5D, 61D, 0.5D);
    try (TestAdapt adapt = TestAdapt.start(platform, List.of(SkillPickaxes.class))) {
      AdaptPlayer profile = adapt.join(player);
      PickaxeGlowMiner miner = learn(profile);

      pulse(miner, player, 5);
      assertThat(recording.lit()).as("no helmet, no light").isEmpty();

      player.setEquipment(EquipmentSlot.HEAD, FakeItem.of("iron_helmet"));
      pulse(miner, player, 5);
      assertThat(recording.lit()).as("another helmet gives no light").isEmpty();

      player.setEquipment(EquipmentSlot.HEAD, FakeItem.of("golden_helmet"));
      pulse(miner, player, 5);
      assertThat(recording.lit()).hasSize(6).containsKey(new BlockPos(1, 61, 0));
      assertThat(recording.lit().values()).containsOnly(15);

      player.setEquipment(EquipmentSlot.HEAD, FakeItem.of("air"));
      pulse(miner, player, 1);
      assertThat(recording.lit()).isEmpty();
      assertThat(recording.restored).hasSize(6).allMatch((BlockPos pos) -> !world.blockAt(pos.x(), pos.y(), pos.z()).type().equals(LIGHT));
      assertThat(adapt.handlerFailures()).isEmpty();
    }
  }

  private static void pulse(PickaxeGlowMiner miner, FakePlayer player, int ticks) {
    for (int tick = 0; tick < ticks; tick++) {
      miner.pulse(player);
    }
  }

  private static PickaxeGlowMiner learn(AdaptPlayer profile) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("pickaxe");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof PickaxeGlowMiner miner) {
        profile.getData().getSkillLine("pickaxe").setAdaptation(adaptation, 1);
        return miner;
      }
    }
    throw new AssertionError("Glow Miner is not registered");
  }

  private static int light(Id type) {
    PickaxeGlowMiner.Tier tier = PickaxeGlowMiner.tier(type, false);
    return tier == null ? 0 : tier.light(new PickaxeGlowMiner.Config());
  }

  private static final class RecordingLights implements GlowMinerField.Lights {
    private final Map<BlockPos, Integer> shown = new HashMap<>();

    @Override
    public void show(int x, int y, int z, int level, boolean waterlogged) {
      shown.put(new BlockPos(x, y, z), level);
    }

    @Override
    public void restore(int x, int y, int z) {
      shown.remove(new BlockPos(x, y, z));
    }
  }

  private static final class RecordingViewers implements InvocationHandler {
    private final Map<BlockPos, Integer> lit = new HashMap<>();
    private final List<BlockPos> restored = new ArrayList<>();

    ViewerHost host() {
      return (ViewerHost) Proxy.newProxyInstance(ViewerHost.class.getClassLoader(), new Class<?>[]{ViewerHost.class}, this);
    }

    synchronized Map<BlockPos, Integer> lit() {
      return new HashMap<>(lit);
    }

    @Override
    public synchronized Object invoke(Object proxy, Method method, Object[] args) {
      if (method.getName().equals("sendBlockState")) {
        Loc at = (Loc) args[1];
        BlockStateRef state = (BlockStateRef) args[2];
        BlockPos pos = new BlockPos(at.blockX(), at.blockY(), at.blockZ());
        if (state.type().equals(LIGHT)) {
          lit.put(pos, Integer.parseInt(state.property("level")));
        } else {
          lit.remove(pos);
          restored.add(pos);
        }
        return true;
      }
      Class<?> type = method.getReturnType();
      if (type == boolean.class) {
        return false;
      }
      if (type == int.class) {
        return 0;
      }
      if (type == java.util.Collection.class) {
        return List.of();
      }
      return null;
    }
  }
}
