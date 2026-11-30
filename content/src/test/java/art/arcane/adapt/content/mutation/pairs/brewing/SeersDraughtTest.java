package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.fx.ViewerDisplayPort;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Brewing leading Discovery, first ability: Seer's Draught shows ores and loot under your Night Vision. */
class SeersDraughtTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillDiscovery.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void yourNightVisionShowsANearbyOre() {
    bench.ability("brewing", "discovery", AbilitySlot.FIRST, 1);
    bench.handler("brewing", "discovery", AbilitySlot.FIRST, SeersDraught.class);
    Shown shown = new Shown();
    AdaptPorts.install(ViewerDisplayPort.class, shown);
    bench.world.set(2, 60, 0, "iron_ore");

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "night_vision"));
    bench.adapt.awaitTicks(() -> !shown.keys.isEmpty(), 15_000L);

    assertThat(shown.keys).contains("ore-2:60:0");
    AdaptPorts.uninstall(ViewerDisplayPort.class);
  }

  @Test
  void aChestShowsFromFartherThanOres() {
    bench.ability("brewing", "discovery", AbilitySlot.FIRST, 3);
    Shown shown = new Shown();
    AdaptPorts.install(ViewerDisplayPort.class, shown);
    bench.world.set(0, 61, 14, "chest").blockEntity(new BlockPos(0, 61, 14));

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "night_vision"));
    bench.adapt.awaitTicks(() -> !shown.keys.isEmpty(), 15_000L);

    assertThat(shown.keys).contains("ore-0:61:14");
    AdaptPorts.uninstall(ViewerDisplayPort.class);
  }

  @Test
  void anotherBrewShowsNothing() {
    bench.ability("brewing", "discovery", AbilitySlot.FIRST, 3);
    Shown shown = new Shown();
    AdaptPorts.install(ViewerDisplayPort.class, shown);
    bench.world.set(2, 60, 0, "iron_ore");

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));
    bench.advance(80);

    assertThat(shown.keys).isEmpty();
    AdaptPorts.uninstall(ViewerDisplayPort.class);
  }

  private static final class Shown implements ViewerDisplayPort {
    private final List<String> keys = new ArrayList<>();

    @Override
    public boolean showBlock(String channel, String key, PlayerRef viewer, Loc location, BlockStateRef block,
                             Rgb glowColor, int durationTicks) {
      keys.add(key);
      return true;
    }

    @Override
    public boolean showLine(String channel, String key, PlayerRef viewer, Loc start, Loc end, BlockStateRef block,
                            Rgb glowColor, double thickness, int durationTicks) {
      return true;
    }

    @Override
    public boolean showCuboid(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size,
                              BlockStateRef block, Rgb glowColor, boolean inside, int durationTicks) {
      return true;
    }

    @Override
    public boolean showPersistentBlock(String channel, String key, PlayerRef viewer, Loc location,
                                       BlockStateRef block, Rgb glowColor) {
      return true;
    }

    @Override
    public boolean isShowing(String channel, String key, UUID viewerId, Loc location) {
      return false;
    }

    @Override
    public void clearViewer(String channel, UUID viewerId) {
    }

    @Override
    public void clearViewerKey(String channel, String key, UUID viewerId) {
    }

    @Override
    public void clearChannel(String channel) {
    }
  }
}
