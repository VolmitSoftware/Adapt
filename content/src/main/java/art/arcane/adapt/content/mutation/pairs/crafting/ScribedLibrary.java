package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.menu.MenuEntry;
import art.arcane.adapt.content.menu.MenuSheet;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuPaging;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Crafting leading Enchanting, third ability: every enchantment the player unpicks with Unpicked Runes, writes with
 * Etched Reforge or receives from an enchanting table is remembered at its highest unraised level. Sneaking and
 * right-clicking a crafting table with a book opens the library, and a click writes the book again for lapis and
 * experience levels.
 */
public final class ScribedLibrary extends PairAbility<ScribedLibrary.Config> {
  public static final Id ID = Signature.id(new MutationSlot(new SkillPair(Id.adapt("crafting"), Id.adapt("enchanting")),
      AbilitySlot.THIRD));
  private static final Id BOOK = Id.minecraft("book");
  private static final Id ENCHANTED_BOOK = Id.minecraft("enchanted_book");
  private static final Id LAPIS = Id.minecraft("lapis_lazuli");
  private static final Id CRAFTING_TABLE = Id.minecraft("crafting_table");
  private static final int ITEM_ROWS = 4;
  private static final int PER_PAGE = ITEM_ROWS * MenuSheet.WIDTH;
  private final MutationStore.PlayerSlot<List<String>> learned = MutationStore.player(this, "library", DataCodecs.STRING_LIST, 4096);

  public ScribedLibrary(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lectern"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config config = getConfig();
    statLore(v, Format.f(byLevel(config.lapisPerLevelByLevel, level)), 1);
    statLore(v, Format.f(byLevel(config.xpLevelsPerLevelByLevel, level)), 2);
    statLore(v, onOff(level >= config.treasureFromLevel), 3);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  /**
   * Records what an unpick, a reforge or an enchant gave: each enchantment at {@code level} when that beats what the
   * player's library holds. Does nothing for a player without this ability active.
   */
  public static void learn(PlayerRef player, List<? extends Map.Entry<Id, Integer>> enchantments) {
    ScribedLibrary library = owned(ID, ScribedLibrary.class);
    if (library != null && library.getActiveLevel(player) > 0) {
      library.record(player, enchantments);
    }
  }

  private void record(PlayerRef player, List<? extends Map.Entry<Id, Integer>> enchantments) {
    Map<Id, Integer> known = read(player);
    boolean changed = false;
    for (Map.Entry<Id, Integer> enchantment : enchantments) {
      Id id = enchantment.getKey();
      if (enchantment.getValue() <= 0 || cursed(id)) {
        continue;
      }
      if (enchantment.getValue() > known.getOrDefault(id, 0)) {
        known.put(id, enchantment.getValue());
        changed = true;
      }
    }
    if (changed) {
      write(player, known);
    }
  }

  /** The enchantments the player has learned with the highest level of each. */
  Map<Id, Integer> library(PlayerRef player) {
    return read(player);
  }

  private Map<Id, Integer> read(PlayerRef player) {
    Map<Id, Integer> known = new TreeMap<>((Id a, Id b) -> a.toString().compareTo(b.toString()));
    for (String entry : learned.getOr(player, List::of)) {
      int split = entry.indexOf('=');
      if (split > 0) {
        try {
          known.put(Id.parse(entry.substring(0, split)), Integer.parseInt(entry.substring(split + 1)));
        } catch (RuntimeException ignored) {
          // a damaged entry is forgotten and learned again
        }
      }
    }
    return known;
  }

  private void write(PlayerRef player, Map<Id, Integer> known) {
    List<String> entries = new ArrayList<>();
    known.forEach((Id id, Integer level) -> entries.add(id + "=" + level));
    learned.set(player, entries);
  }

  private boolean cursed(Id enchantment) {
    return Set.of(getConfig().cursed).contains(enchantment.path());
  }

  private boolean treasure(Id enchantment) {
    return Set.of(getConfig().treasure).contains(enchantment.path());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EnchantItemEvent e) {
    if (e.isCancelled() || getActiveLevel(e.player()) <= 0) {
      return;
    }
    record(e.player(), new ArrayList<>(e.enchantsToAdd().entrySet()));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef table = e.clickedBlock();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || table == null
        || !CRAFTING_TABLE.equals(table.type()) || !player.isSneaking() || getActiveLevel(player) <= 0
        || !BOOK.equals(player.inventory().mainHand().type())) {
      return;
    }
    e.setCancelled(true);
    open(player, table, 0);
  }

  private void open(PlayerRef player, BlockRef table, int page) {
    ChestMenu menu = menu(player, table, page);
    if (menu == null) {
      HudStatus.show(player, Text.key(PairMessages.signatureKey(getSlot()) + ".empty").resolve(player));
      return;
    }
    AdaptApi.platform().menus().open(player, menu);
  }

  /** The library page for {@code player}; null when they have learned nothing yet. */
  @Nullable ChestMenu menu(PlayerRef player, BlockRef table, int page) {
    List<Map.Entry<Id, Integer>> entries = new ArrayList<>(read(player).entrySet());
    if (entries.isEmpty()) {
      return null;
    }
    MenuPaging paging = MenuSheet.paging(page, entries.size(), PER_PAGE);
    int start = paging.page() * PER_PAGE;
    int end = Math.min(entries.size(), start + PER_PAGE);
    int itemRows = Math.max(1, (end - start + MenuSheet.WIDTH - 1) / MenuSheet.WIDTH);
    int level = getActiveLevel(player);
    MenuSheet sheet = MenuSheet.themed(itemRows + 1).layout(MenuLayout.LIST).theme(Id.adapt("crafting"))
        .title(Text.key(PairMessages.signatureKey(getSlot()) + ".title").resolve(player))
        .pager(itemRows, paging, player, (MenuClick click, int turned) -> refresh(click, table, turned))
        .closer(itemRows, player);
    int current = paging.page();
    for (int index = start; index < end; index++) {
      int shown = index - start;
      Map.Entry<Id, Integer> entry = entries.get(index);
      boolean locked = treasure(entry.getKey()) && level < getConfig().treasureFromLevel;
      MenuEntry button = MenuEntry.of(ENCHANTED_BOOK)
          .name(TextFormat.WHITE + title(entry.getKey()) + " " + entry.getValue())
          .lore(TextFormat.GRAY + (locked
              ? Text.key(PairMessages.signatureKey(getSlot()) + ".locked").with("level", getConfig().treasureFromLevel).resolve(player)
              : Text.key(PairMessages.signatureKey(getSlot()) + ".cost").with("lapis", lapis(entry.getValue(), level))
                  .with("levels", levels(entry.getValue(), level)).resolve(player)))
          .role(MenuRole.ENTRY)
          .on(ClickKind.LEFT, (MenuClick click) -> {
            write(player, table, entry.getKey(), entry.getValue());
            refresh(click, table, current);
          });
      sheet.set((shown % MenuSheet.WIDTH) - (MenuSheet.WIDTH / 2), shown / MenuSheet.WIDTH, button);
    }
    return sheet.build();
  }

  private void refresh(MenuClick click, BlockRef table, int page) {
    ChestMenu next = menu(click.viewer(), table, page);
    if (next == null) {
      MenuSheet.close(click);
    } else {
      click.session().update(next);
    }
  }

  private int lapis(int enchantmentLevel, int level) {
    return enchantmentLevel * byLevel(getConfig().lapisPerLevelByLevel, level);
  }

  private int levels(int enchantmentLevel, int level) {
    return enchantmentLevel * byLevel(getConfig().xpLevelsPerLevelByLevel, level);
  }

  private static String title(Id enchantment) {
    return Format.capitalizeWords(enchantment.path().replace('_', ' '));
  }

  /** Writes a book of {@code enchantment} at its learned level for a click in the menu; false when it is refused. */
  boolean write(PlayerRef player, BlockRef table, Id enchantment, int knownLevel) {
    int level = getActiveLevel(player);
    Integer held = read(player).get(enchantment);
    if (level <= 0 || held == null || held < knownLevel || (treasure(enchantment) && level < getConfig().treasureFromLevel)) {
      return false;
    }
    int lapis = lapis(held, level);
    int levels = levels(held, level);
    if (!player.inventory().contains(BOOK, 1) || !player.inventory().contains(LAPIS, lapis) || player.level() < levels) {
      HudStatus.show(player, Text.key(PairMessages.signatureKey(getSlot()) + ".need").with("lapis", lapis)
          .with("levels", levels).resolve(player));
      return false;
    }
    return fire(player, null, table.center(), false, new Writing(enchantment, held, lapis, levels));
  }

  @Override
  public Outcome run(BlockUse use) {
    Writing writing = context(Writing.class);
    if (writing == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    if (player.inventory().removeItem(BOOK, 1) < 1) {
      return Outcome.MISSED;
    }
    player.inventory().removeItem(LAPIS, writing.lapis());
    player.giveExpLevels(-writing.levels());
    ItemRef written = AdaptApi.platform().host().items().create(ENCHANTED_BOOK, 1);
    written.setStoredEnchantment(writing.enchantment(), writing.level());
    Refunds.give(player, written);
    Loc table = player.openMenuLocation();
    Loc at = table == null ? player.location() : table.add(0.5D, 0.5D, 0.5D);
    cue(at, new FxCue(CraftingPairCues.SCRIBED_LIBRARY, FxArgs.builder().integer("level", writing.level())
            .flag("treasure", treasure(writing.enchantment())).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.ENCHANT, 24, 0, 1D, 0, 0.5D, 0.3D)
            .sound(Id.minecraft("entity.villager.work_librarian"), 0.8F, 1F));
    return Outcome.QUIET;
  }

  private record Writing(Id enchantment, int level, int lapis, int levels) {
  }

  @ConfigDescription("Enchantments unpicked, reforged or enchanted are learned, and a book plus lapis and experience levels writes any of them again at the learned level.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Lapis per enchantment level of a written book at levels 1, 2 and 3.", impact = "Higher values make writing a book dearer.")
    int[] lapisPerLevelByLevel = {3, 2, 1};
    @ConfigDoc(value = "Experience levels per enchantment level of a written book at levels 1, 2 and 3.", impact = "Higher values make writing a book dearer.")
    int[] xpLevelsPerLevelByLevel = {3, 2, 2};
    @ConfigDoc(value = "The ability level from which treasure enchantments can be written.", impact = "Lower values open treasure enchantments sooner.")
    int treasureFromLevel = 3;
    @ConfigDoc(value = "Treasure enchantments, as vanilla names without the minecraft prefix.", impact = "Listed enchantments need the treasure level to be written.")
    String[] treasure = {"mending", "frost_walker", "swift_sneak", "soul_speed"};
    @ConfigDoc(value = "Curses, as vanilla names without the minecraft prefix.", impact = "Listed enchantments are never learned.")
    String[] cursed = {"binding_curse", "vanishing_curse"};
  }
}
