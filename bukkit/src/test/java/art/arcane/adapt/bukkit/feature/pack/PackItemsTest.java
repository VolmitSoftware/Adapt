package art.arcane.adapt.bukkit.feature.pack;

import art.arcane.adapt.TestVersion;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.client.protocol.PanelTile;
import art.arcane.adapt.client.server.panel.PanelViews;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.theme.ToneRule;
import art.arcane.adapt.content.adaptation.discovery.Scholar;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.pack.manifest.PackManifest;
import art.arcane.adapt.pack.surface.SlotLook;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuIcon;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedConstruction;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

class PackItemsTest {
  private static final SlotLook FRAMED = SlotLook.of(Id.adapt("ui/card"), "adapt:tome", 0, PageTone.LIGHT);
  private static final List<String> NEVER_USED = List.of("enchantable", "enchantments", "repair_cost", "use_effects", "attribute_modifiers",
      "rarity", "break_sound", "swing_animation", "attack_animation", "interact_animation", "item_name");

  @Test
  void aDrawnSlotDropsEveryDefaultItNeverUses() {
    MenuIcon icon = MenuIcon.of(PackManifest.CARRIER, "Back", List.of());

    assertThat(PackItems.unused(icon, FRAMED)).containsAll(NEVER_USED).contains("lore", "tooltip_display", "max_stack_size")
        .doesNotContain("item_model", "custom_name", "tooltip_style", "custom_model_data");
  }

  @Test
  void aDrawnSlotKeepsLoreItHasAStackCountItShowsAndAHiddenTooltip() {
    MenuIcon icon = MenuIcon.of(PackManifest.CARRIER, "3 Knowledge", List.of("Agility: 3")).withAmount(3);

    assertThat(PackItems.unused(icon, FRAMED)).containsAll(NEVER_USED).doesNotContain("lore", "max_stack_size");
    assertThat(PackItems.unused(icon, SlotLook.hidden(Id.adapt("ui/blank")))).doesNotContain("tooltip_display");
  }

  @Test
  void framedTooltipTextStartsInTheTextInkAndPlainTooltipsStayAsTheyAre() {
    String ink = "§x§2§e§2§2§1§6";

    assertThat(PackItems.text("0/0 Power", FRAMED)).isEqualTo(ink + "0/0 Power");
    assertThat(PackItems.text("§x§2§3§4§0§6§eBlue§r rest", FRAMED)).isEqualTo("§x§2§3§4§0§6§eBlue" + ink + " rest");
    assertThat(PackItems.text("0/0 Power", null)).isEqualTo("0/0 Power");
    assertThat(PackItems.text("Hidden", SlotLook.hidden(Id.adapt("ui/blank")))).isEqualTo("Hidden");
  }

  @Test
  void aDarkFrameInksTooltipTextInTheDarkTextInk() {
    SlotLook dark = SlotLook.of(Id.adapt("ui/card"), "adapt:dark/tome", 0, PageTone.DARK);
    int text = ToneRule.dark(0x2E2216) & 0xFFFFFF;
    StringBuilder ink = new StringBuilder("§x");
    for (char digit : String.format("%06x", text).toCharArray()) {
      ink.append('§').append(digit);
    }

    assertThat(PackItems.text("0/0 Power", dark)).isEqualTo(ink + "0/0 Power");
    assertThat(PackItems.text("§x§2§3§4§0§6§eBlue", dark)).doesNotContain("§2§3§4§0§6§e");
  }

  @Test
  void realItemsAndUndrawnSlotsKeepTheirComponents() {
    assertThat(PackItems.unused(MenuIcon.of(Id.minecraft("string"), "String", List.of()), FRAMED)).isEmpty();
    assertThat(PackItems.unused(MenuIcon.of(PackManifest.CARRIER, "Plain", List.of()), null)).isEmpty();
  }

  @Test
  void scholarNetherTileGlintsOnlyWhilePicked(@TempDir Path data) {
    TestVersion.mockBlockAndItemRegistries();
    HostMenus menus = mock(HostMenus.class);
    MenuSession session = mock(MenuSession.class);
    List<ChestMenu> views = new ArrayList<>();
    when(menus.open(any(), any())).thenAnswer(call -> {
      views.add(call.getArgument(1));
      return session;
    });
    when(session.isOpen()).thenReturn(true);
    doAnswer(call -> {
      views.add(call.getArgument(0));
      return null;
    }).when(session).update(any());
    TestPlatform platform = TestPlatform.builder(data).menus(menus).build();
    FakePlayer player = platform.player("Scholar", 0.5D, 61D, 0.5D);
    try (TestAdapt adapt = TestAdapt.start(platform, List.of(SkillDiscovery.class, SkillNether.class))) {
      var profile = adapt.join(player);
      Skill<?> discovery = adapt.core().getAdaptServer().getSkillRegistry().getSkill("discovery");
      Skill<?> nether = adapt.core().getAdaptServer().getSkillRegistry().getSkill("nether");
      PlayerSkillLine line = profile.getData().getSkillLine("discovery");
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
      assertThat(SkillMasterworks.masterwork(profile.getData(), discovery)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
      line.giveKnowledge(200L);
      assertThat(Masteries.buy(profile.getData(), discovery, Masteries.group(discovery, Scholar.ID)))
          .isEqualTo(Masteries.Purchase.BOUGHT);
      assertThat(discovery.openMasteryMenu(player, Scholar.ID)).isTrue();
      Id star = Id.minecraft("nether_star");
      assertThat(nether.getIcon().item()).isEqualTo(star);
      int slot = views.getLast().buttons().entrySet().stream()
          .filter(entry -> nether.getDisplayName().equals(entry.getValue().icon().name())).findFirst().orElseThrow().getKey();
      MenuClick click = new MenuClick(player, session, slot, ClickKind.LEFT);

      assertNetherTile(views.getLast(), slot, false);
      views.getLast().button(slot).action().click(click);
      assertNetherTile(views.getLast(), slot, true);
      assertThat(views.getLast().button(slot).icon().lore()).containsExactly("Skipped");
      views.getLast().button(slot).action().click(click);
      assertNetherTile(views.getLast(), slot, false);
      assertThat(packGlint(MenuIcon.of(star, "Other menu", List.of()).withGlint(false)))
          .as("Nether Star keeps its intrinsic glint in other menus").isTrue();
    }
  }

  private static void assertNetherTile(ChestMenu menu, int slot, boolean picked) {
    MenuIcon icon = menu.button(slot).icon();
    assertThat(packGlint(icon)).as("Nether pack glint with picked=%s", picked).isEqualTo(picked);
    assertThat(icon.type()).isEqualTo(Id.minecraft("nether_wart"));
    assertThat(menu.button(slot).hint()).isEqualTo(MenuHint.toggle(picked));
    PanelTile tile = PanelViews.view(1, 1, menu).tiles().stream().filter(entry -> entry.slot() == slot)
        .findFirst().orElseThrow();
    assertThat(tile.icon().itemId()).isEqualTo("minecraft:nether_wart");
    assertThat(tile.glint()).isEqualTo(picked);
  }

  private static boolean packGlint(MenuIcon icon) {
    AtomicReference<Boolean> override = new AtomicReference<>();
    AtomicReference<Material> material = new AtomicReference<>();
    ItemMeta meta = mock(ItemMeta.class);
    doAnswer(call -> {
      override.set(call.getArgument(0));
      return null;
    }).when(meta).setEnchantmentGlintOverride(any(Boolean.class));
    try (MockedConstruction<ItemStack> stacks = mockConstruction(ItemStack.class, (stack, context) -> {
      material.set((Material) context.arguments().getFirst());
      when(stack.getItemMeta()).thenReturn(meta);
    })) {
      PackItems.dressed(icon, null);
      assertThat(stacks.constructed()).hasSize(1);
    }
    assertThat(material.get()).isIn(Material.NETHER_STAR, Material.NETHER_WART);
    return override.get() == null ? material.get() == Material.NETHER_STAR : override.get();
  }
}
