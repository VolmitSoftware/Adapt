package art.arcane.adapt.engine.xp;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.xp.XpAward;
import art.arcane.adapt.engine.component.ComponentSupport;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.engine.data.WorldDataPort.Placement;
import art.arcane.adapt.engine.mutation.upgrade.UpgradeXp;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class XpProtectionsTest extends AdaptTestBase {
  private static final FakeWorld WORLD = new FakeWorld("world");

  @Test
  void turningProtectionsOffPaysFarmedSourcesAndStopsFreshnessDecay() throws Exception {
    assertThat(new AdaptConfig().isXpProtections()).isTrue();
    FakeLiving spawnerMob = new FakeLiving(Id.minecraft("zombie"), new Loc(WORLD, 0D, 64D, 0D));
    MobOrigin.record(spawnerMob, CreatureSpawnEvent.Reason.SPAWNER);
    BlockRef placed = block();
    try (PlacementStore placements = new PlacementStore()) {
      placements.put(placed, new Placement((int) (System.currentTimeMillis() / 1000L), 0, 0));

      AdaptConfig previous = install(TomlCodec.fromToml("", AdaptConfig.class));
      try {
        assertThat(MobOrigin.isFarmed(XpTuning.GLOBAL, spawnerMob)).isTrue();
        assertThat(XpProvenance.breakXpMultiplier(XpTuning.GLOBAL, placed)).isZero();
        assertThat(UpgradeXp.naturalBlock(XpTuning.GLOBAL, placed)).isFalse();
        assertThat(freshnessAfterAward()).isLessThan(1D);

        install(TomlCodec.fromToml("xpProtections = false\n", AdaptConfig.class));
        assertThat(MobOrigin.isFarmed(XpTuning.GLOBAL, spawnerMob)).isFalse();
        assertThat(XpProvenance.breakXpMultiplier(XpTuning.GLOBAL, placed)).isEqualTo(1D);
        assertThat(UpgradeXp.naturalBlock(XpTuning.GLOBAL, placed)).isTrue();
        assertThat(XpProvenance.isPlayerPlaced(placed)).isTrue();
        assertThat(freshnessAfterAward()).isEqualTo(1D);
      } finally {
        install(previous);
      }
    }
  }

  @Test
  void turningProtectionsOffPaysBlocksMinedAgainAtOneSpotInFull() throws Exception {
    BlockRef spot = block();
    AtomicInteger earnings = new AtomicInteger();
    boolean hadPort = AdaptPorts.isInstalled(WorldDataPort.class);
    WorldDataPort previousPort = AdaptPorts.get(WorldDataPort.class, WorldDataPort.NONE);
    AdaptPorts.install(WorldDataPort.class, countingEarnings(earnings));
    AdaptConfig previous = install(TomlCodec.fromToml("", AdaptConfig.class));
    try {
      assertThat(ComponentSupport.blockXP(XpTuning.GLOBAL, spot, 12D)).isEqualTo(12D);
      assertThat(ComponentSupport.blockXP(XpTuning.GLOBAL, spot, 12D)).isEqualTo(12D);
      assertThat(ComponentSupport.blockXP(XpTuning.GLOBAL, spot, 12D)).isEqualTo(6D);
      assertThat(XpProvenance.repeatBreakMultiplier(XpTuning.GLOBAL, spot)).isEqualTo(1D / 3D);

      install(TomlCodec.fromToml("xpProtections = false\n", AdaptConfig.class));
      assertThat(ComponentSupport.blockXP(XpTuning.GLOBAL, spot, 12D)).isEqualTo(12D);
      assertThat(XpProvenance.repeatBreakMultiplier(XpTuning.GLOBAL, spot)).isEqualTo(1D);
      assertThat(earnings.get()).isEqualTo(6);

      install(TomlCodec.fromToml("", AdaptConfig.class));
      assertThat(XpProvenance.repeatBreakMultiplier(XpTuning.GLOBAL, spot)).isEqualTo(1D / 6D);
    } finally {
      install(previous);
      if (hadPort) {
        AdaptPorts.install(WorldDataPort.class, previousPort);
      } else {
        AdaptPorts.uninstall(WorldDataPort.class);
      }
    }
  }

  @Test
  void repeatBlocksOverrideDecidesSameSpotDecayForItsSkill() throws Exception {
    BlockRef spot = block();
    AtomicInteger earnings = new AtomicInteger(3);
    boolean hadPort = AdaptPorts.isInstalled(WorldDataPort.class);
    WorldDataPort previousPort = AdaptPorts.get(WorldDataPort.class, WorldDataPort.NONE);
    AdaptPorts.install(WorldDataPort.class, countingEarnings(earnings));
    AdaptConfig previous = install(TomlCodec.fromToml("", AdaptConfig.class));
    try {
      SkillConfig off = new SkillConfig();
      off.xpProtections.repeatBlocks = "off";
      SkillConfig inheritsOff = new SkillConfig();
      inheritsOff.xpProtections.all = "off";
      inheritsOff.xpProtections.repeatBlocks = "inherit";
      assertThat(XpProvenance.repeatBreakMultiplier(XpTuning.resolve("adapt:pickaxes", off), spot)).isEqualTo(1D);
      assertThat(XpProvenance.repeatBreakMultiplier(XpTuning.resolve("adapt:pickaxes", inheritsOff), spot)).isEqualTo(1D);
      assertThat(XpProvenance.repeatBreakMultiplier(XpTuning.resolve("adapt:pickaxes", new SkillConfig()), spot))
          .isEqualTo(1D / 5D);

      install(TomlCodec.fromToml("xpProtections = false\n", AdaptConfig.class));
      SkillConfig on = new SkillConfig();
      on.xpProtections.repeatBlocks = "on";
      assertThat(XpProvenance.repeatBreakMultiplier(XpTuning.resolve("adapt:pickaxes", on), spot)).isEqualTo(1D / 6D);
      assertThat(XpProvenance.repeatBreakMultiplier(XpTuning.resolve("adapt:pickaxes", new SkillConfig()), spot))
          .isEqualTo(1D);
    } finally {
      install(previous);
      if (hadPort) {
        AdaptPorts.install(WorldDataPort.class, previousPort);
      } else {
        AdaptPorts.uninstall(WorldDataPort.class);
      }
    }
  }

  /** One block spot whose earnings count up as the mod and Bukkit world data do: 1, 1, 1/2, 1/3 and on. */
  private static WorldDataPort countingEarnings(AtomicInteger earnings) {
    return new WorldDataPort() {
      @Override
      public double reportEarnings(BlockRef block) {
        return 1D / Math.max(1, earnings.getAndIncrement());
      }

      @Override
      public double getEarningsMultiplier(BlockRef block) {
        return 1D / Math.max(1, earnings.get());
      }

      @Override
      public Placement placement(BlockRef block) {
        return null;
      }

      @Override
      public void setPlacement(BlockRef block, Placement placement) {
      }

      @Override
      public void clearPlacement(BlockRef block) {
      }

      @Override
      public UUID blockOwner(BlockRef block) {
        return null;
      }

      @Override
      public void setBlockOwner(BlockRef block, UUID owner) {
      }
    };
  }

  private static double freshnessAfterAward() {
    PlayerSkillLine line = new PlayerSkillLine();
    line.setLine("adapt:pickaxes");
    line.award(null, XpAward.gameplay(50D, "stone"), 50D, new XpEarnings());
    return line.getFreshness();
  }

  private static BlockRef block() {
    BlockRef block = mock(BlockRef.class);
    when(block.type()).thenReturn(Id.minecraft("stone"));
    when(block.pos()).thenReturn(new BlockPos(4, 64, 4));
    when(block.x()).thenReturn(4);
    when(block.y()).thenReturn(64);
    when(block.z()).thenReturn(4);
    return block;
  }

  private static AdaptConfig install(AdaptConfig config) throws ReflectiveOperationException {
    Field field = AdaptConfig.class.getDeclaredField("config");
    field.setAccessible(true);
    AdaptConfig previous = (AdaptConfig) field.get(null);
    field.set(null, config);
    return previous;
  }
}
