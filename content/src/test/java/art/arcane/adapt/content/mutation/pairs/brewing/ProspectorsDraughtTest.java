package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.fx.ViewerDisplayPort;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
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

/** Brewing leading Pickaxe, first ability: Prospector's Draught runs free Quarry Sense scans after a drink. */
class ProspectorsDraughtTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillPickaxes.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }
  @Test
  void drinkingYourBrewRevealsANearbyOreWithNoPickaxe() {
    bench.ability("brewing", "pickaxe", AbilitySlot.FIRST, 1);
    bench.handler("brewing", "pickaxe", AbilitySlot.FIRST, ProspectorsDraught.class);
    Shown displays = new Shown();
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    bench.world.set(3, 60, 0, "diamond_ore");

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));
    bench.adapt.awaitTicks(() -> !displays.shown.isEmpty(), 15_000L);

    assertThat(displays.shown).contains("ore-3:60:0");
    AdaptPorts.uninstall(ViewerDisplayPort.class);
  }

  @Test
  void theScanRepeatsWhileThePotionLasts() {
    bench.ability("brewing", "pickaxe", AbilitySlot.FIRST, 3);
    Shown displays = new Shown();
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    bench.world.set(3, 60, 0, "diamond_ore");

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));
    bench.adapt.awaitTicks(() -> displays.shown.size() >= 2, 15_000L);

    assertThat(displays.shown.size()).isGreaterThanOrEqualTo(2);
    AdaptPorts.uninstall(ViewerDisplayPort.class);
  }

  @Test
  void aPotionSomeoneElseBrewedScansNothing() {
    bench.ability("brewing", "pickaxe", AbilitySlot.FIRST, 3);
    Shown displays = new Shown();
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    bench.world.set(3, 60, 0, "diamond_ore");

    BrewTestKit.drink(bench, Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness")));
    bench.advance(100);

    assertThat(displays.shown).isEmpty();
    AdaptPorts.uninstall(ViewerDisplayPort.class);
  }

  private static final class Shown implements ViewerDisplayPort {
    private final List<String> shown = new ArrayList<>();

    @Override
    public boolean showBlock(String channel, String key, PlayerRef viewer, Loc location, BlockStateRef block,
                             Rgb glowColor, int durationTicks) {
      shown.add(key);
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
