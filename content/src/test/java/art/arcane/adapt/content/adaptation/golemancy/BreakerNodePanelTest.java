package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.content.golem.GolemTestItems;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.gui.NodePanelContext;
import art.arcane.adapt.content.golem.gui.NodePanelControl;
import art.arcane.adapt.content.golem.gui.PanelLooks;
import art.arcane.adapt.content.golem.gui.NodePanels;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.content.golem.node.NodeRecord;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

class BreakerNodePanelTest extends AdaptTestBase {
  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-0000000024d1");
  private static final NodeKey KEY = new NodeKey(CropField.WORLD, 0, 63, 0, BlockFace.UP);

  private final GolemBreakerCore.Config config = new GolemBreakerCore.Config();
  private final PlayerRef viewer = mock(PlayerRef.class);
  private GolemBreakerCore core;
  private BreakerNodePanel panel;

  @BeforeEach
  void setUp() {
    core = mock(GolemBreakerCore.class);
    lenient().when(core.config()).thenReturn(config);
    lenient().when(viewer.uuid()).thenReturn(OWNER);
    panel = new BreakerNodePanel(core, type -> GolemTestItems.stack(type, 1));
  }

  @Test
  void aNodeWithoutAWhitelistFilterAsksForBlocks() {
    level(5);

    NodePanelControl empty = panel.controls(context(record(true))).getFirst();
    NodePanelControl ready = panel.controls(context(record(true, Id.minecraft("cobblestone")))).getFirst();
    NodePanelControl blacklist = panel.controls(context(record(false, Id.minecraft("cobblestone")))).getFirst();

    assertThat(plain(empty.name())).isEqualTo("Add Blocks to the Whitelist Filter");
    assertThat(empty.icon().type()).isEqualTo(Id.minecraft("barrier"));
    assertThat(plain(blacklist.name())).isEqualTo("Add Blocks to the Whitelist Filter");
    assertThat(plain(ready.name())).isEqualTo("Breaks the Blocks in the Filter");
    assertThat(ready.icon().type()).isEqualTo(Id.minecraft("iron_pickaxe"));
    assertThat(lore(ready)).containsExactly("Breakers break only blocks a whitelist filter lists");
    assertThat(ready.leftClick()).isNull();
    assertThat(ready.rightClick()).isNull();
  }

  @Test
  void theTogglesStayLockedBelowTheirLevels() {
    level(2);

    List<NodePanelControl> controls = panel.controls(context(record(true, Id.minecraft("stone"))));

    assertThat(controls).extracting(NodePanelControl::id).containsExactly("breaker-filter", "breaker-silk", "breaker-fortune");
    assertThat(plain(controls.get(1).name())).isEqualTo("Silk Touch: Off");
    assertThat(lore(controls.get(1))).containsExactly("Unlocks at Breaker Core level 3");
    assertThat(controls.get(1).leftClick()).isNull();
    assertThat(plain(controls.get(2).name())).isEqualTo("Fortune: Off");
    assertThat(lore(controls.get(2))).containsExactly("Unlocks at Breaker Core level 5");
    assertThat(controls.get(2).leftClick()).isNull();
  }

  @Test
  void unlockedTogglesSwitchTheNodeSettingAndTurnEachOtherOff() {
    level(5);
    NodeRecord plain = record(true, Id.minecraft("stone"));

    List<NodePanelControl> controls = panel.controls(context(plain));
    NodeRecord silky = controls.get(1).leftClick().apply(plain);
    List<NodePanelControl> silkyControls = panel.controls(context(silky));
    NodeRecord lucky = silkyControls.get(2).leftClick().apply(silky);
    List<NodePanelControl> luckyControls = panel.controls(context(lucky));

    assertThat(lore(controls.get(1))).containsExactly("Click to switch", "Silk Touch and Fortune turn each other off");
    assertThat(plain(silkyControls.get(1).name())).isEqualTo("Silk Touch: On");
    assertThat(plain(silkyControls.get(2).name())).isEqualTo("Fortune: Off");
    assertThat(plain(luckyControls.get(1).name())).isEqualTo("Silk Touch: Off");
    assertThat(plain(luckyControls.get(2).name())).isEqualTo("Fortune: On");
    assertThat(BreakerRules.on(lucky, BreakerRules.SILK_KEY)).isFalse();
    assertThat(luckyControls.get(2).leftClick().apply(lucky).data()).isEmpty();
  }

  @Test
  void aStoredToggleAboveTheOwnersLevelShowsAsOff() {
    level(3);

    List<NodePanelControl> controls = panel.controls(context(BreakerRules.toggleFortune(record(true, Id.minecraft("stone")))));

    assertThat(plain(controls.get(2).name())).isEqualTo("Fortune: Off");
  }

  @Test
  void panelsUnregisterOnlyTheirOwnRegistration() {
    BreakerNodePanel other = new BreakerNodePanel(core, type -> GolemTestItems.stack(type, 1));
    NodePanels.register(NodeType.BREAKER, panel);

    NodePanels.unregister(NodeType.BREAKER, other);
    assertThat(NodePanels.of(NodeType.BREAKER)).containsSame(panel);

    NodePanels.unregister(NodeType.BREAKER, panel);
    assertThat(NodePanels.of(NodeType.BREAKER)).isEmpty();
  }

  @Test
  void everyControlDrawsItsOwnLookForItsState() {
    level(5);

    List<NodePanelControl> empty = panel.controls(context(record(true)));
    List<NodePanelControl> ready = panel.controls(context(record(true, Id.minecraft("stone"))));

    PanelLooks.assertDrawn(empty);
    PanelLooks.assertDrawn(ready);
    assertThat(empty.getFirst().look()).isNotEqualTo(ready.getFirst().look());
    assertThat(lockedSilk().look()).isEqualTo("golemancy-ui-breaker-silk-off");
  }

  private NodePanelControl lockedSilk() {
    level(1);
    return panel.controls(context(record(true))).get(1);
  }

  private void level(int level) {
    lenient().when(core.ownerEffectLevel(OWNER)).thenReturn(level);
  }

  private NodePanelContext context(NodeRecord record) {
    return new NodePanelContext(viewer, KEY, record, 5);
  }

  private static List<String> lore(NodePanelControl control) {
    List<String> lines = new ArrayList<>(control.lore().size());
    for (String line : control.lore()) {
      lines.add(plain(line));
    }
    return lines;
  }

  private static String plain(String text) {
    return text.replaceAll("§[0-9a-fk-orx]", "");
  }

  private static NodeRecord record(boolean whitelist, Id... filter) {
    List<ItemRef> items = new ArrayList<>(filter.length);
    for (Id type : filter) {
      items.add(GolemTestItems.stack(type, 1));
    }
    return NodeRecord.builder(OWNER, NodeType.BREAKER, BlockFace.UP).filterItems(items).whitelist(whitelist).build();
  }
}
