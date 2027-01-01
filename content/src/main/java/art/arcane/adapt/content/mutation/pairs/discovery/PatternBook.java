package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.crafting.CraftingBulkArtisan;
import art.arcane.adapt.content.adaptation.crafting.upgraded.ArtisansLedger;
import art.arcane.adapt.content.adaptation.discovery.FoundGear;
import art.arcane.adapt.content.adaptation.discovery.upgraded.AtlasGui;
import art.arcane.adapt.content.menu.MenuEntry;
import art.arcane.adapt.content.menu.MenuSheet;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Discovery leading Crafting, second ability: a sneaking right click into the air with found gear takes its
 * enchantments as a pattern for that kind of item, and the gear of that kind you craft comes out enchanted the same way
 * while the pattern has uses left.
 */
public final class PatternBook extends PairAbility<PatternBook.Config> {
  static final Id CUE = Id.adapt("discovery/pattern_book");
  /** On a crafted result: 1 while its pattern use is still owed, 2 once it was charged. */
  static final DataKey<Byte> PATTERNED = DataKey.adapt("pattern_book", DataCodecs.BYTE);
  private static final byte OWED = 1;
  private static final byte CHARGED = 2;
  private static final Id TREASURE = Id.minecraft("treasure");
  private static final Id CURSE = Id.minecraft("curse");
  private static final List<String> KINDS = List.of("helmet", "chestplate", "leggings", "boots", "sword", "pickaxe",
      "axe", "shovel", "hoe", "crossbow", "bow");

  private final MutationStore.PlayerSlot<List<String>> patterns;
  private final List<Subscription> hooks;

  public PatternBook(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flower_banner_pattern"));
    patterns = MutationStore.player(this, "patterns", DataCodecs.STRING_LIST, getConfig().patternBytes);
    hooks = List.of(CraftingBulkArtisan.onBonusCraft(this::bonusCrafted), ArtisansLedger.onResult(this::ledgerResult),
        AtlasGui.addPage(new PatternsPage()));
  }

  @Handle
  public void on(AdaptStoppingEvent e) {
    hooks.forEach(Subscription::cancel);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, uses(level), 1);
    statLore(v, slots(level), 2);
    statLore(v, TextFormat.GREEN, "", "", 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  @ReceiveCancelledEvents
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || e.hand() != Hand.MAIN_HAND || !e.startsAirItemUse() || !player.isSneaking()
        || getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef hand = player.inventory().mainHand();
    if (FoundGear.isFound(hand) && kind(hand.type()) != null) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    PlayerRef player = use.player();
    ItemRef hand = player.inventory().mainHand();
    String kind = kind(hand.type());
    if (e == null || kind == null || !FoundGear.isFound(hand)) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    Map<Id, Integer> taken = takeable(hand);
    if (taken.isEmpty()) {
      HudStatus.show(player, TextFormat.GRAY + message("nothing").resolve(player));
      return Outcome.MISSED;
    }
    List<Pattern> kept = read(player);
    kept.removeIf((Pattern pattern) -> pattern.kind().equals(kind));
    if (kept.size() >= slots(use.level())) {
      HudStatus.show(player, TextFormat.RED + message("full").resolve(player));
      return Outcome.MISSED;
    }
    kept.add(new Pattern(kind, taken, uses(use.level())));
    if (!write(player, kept)) {
      return Outcome.MISSED;
    }
    player.inventory().setMainHand(AdaptApi.platform().host().items().empty());
    HudStatus.show(player, TextFormat.AQUA + message("taken").withMarkup("kind", kind).resolve(player));
    show(player, false);
    return Outcome.QUIET;
  }

  /** Shows the pattern on the result of a craft of its kind while it has uses left. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareItemCraftEvent e) {
    ItemRef result = e.result();
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (e.repair() || result == null || result.isEmpty() || level <= 0) {
      return;
    }
    Pattern pattern = pattern(player, result.type());
    if (pattern != null && result.enchantments().isEmpty()) {
      ItemRef stamped = apply(pattern, result.copy(), level);
      stamped.data().set(PATTERNED, OWED);
      e.setResult(stamped);
    }
  }

  /** A shift-click that would make more patterned pieces than the pattern has uses is refused. */
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void guard(CraftItemEvent e) {
    ItemRef result = e.currentItem();
    if (result == null || result.isEmpty() || result.data().get(PATTERNED) == null) {
      return;
    }
    PlayerRef player = e.player();
    Pattern pattern = getActiveLevel(player) <= 0 ? null : pattern(player, result.type());
    boolean shift = e.click() == ClickKind.SHIFT_LEFT || e.click() == ClickKind.SHIFT_RIGHT;
    if (pattern == null || (shift && pattern.uses() < batches(e.matrix()) * Math.max(1, result.amount()))) {
      e.setCancelled(true);
      HudStatus.show(player, TextFormat.RED + message("short").resolve(player));
    }
  }

  /** Charges one use per patterned item the craft actually made. */
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void charge(CraftItemEvent e) {
    ItemRef result = e.currentItem();
    if (result == null || result.isEmpty() || result.data().get(PATTERNED) == null) {
      return;
    }
    PlayerRef player = e.player();
    Id type = result.type();
    SkillCrafting.afterCraft(e, receipt -> {
      if (receipt.made() > 0) {
        spend(player, type, receipt.made());
        show(player, true);
      }
    });
  }

  /** Bulk Artisan's extra stacks copy the patterned result, so each piece in them costs a use too. */
  private void bonusCrafted(PlayerRef player, ItemRef made) {
    Byte mark = made.data().get(PATTERNED);
    if (mark != null && mark == OWED && getActiveLevel(player) > 0) {
      spend(player, made.type(), made.amount());
    }
  }

  /** A Ledger craft is enchanted and charged here; its stack then reaches the bonus listener already charged. */
  private ItemRef ledgerResult(PlayerRef player, Id result, ItemRef made) {
    int level = getActiveLevel(player);
    Pattern pattern = level <= 0 ? null : pattern(player, made.type());
    if (pattern == null || pattern.uses() < made.amount() || !made.enchantments().isEmpty()) {
      return made;
    }
    ItemRef stamped = apply(pattern, made.copy(), level);
    stamped.data().set(PATTERNED, CHARGED);
    spend(player, made.type(), made.amount());
    return stamped;
  }

  /** The pattern's enchantments on {@code item}; at the raise level one of them a level higher, never past its max. */
  ItemRef apply(Pattern pattern, ItemRef item, int level) {
    RegistryLookup registries = AdaptApi.platform().host().registries();
    boolean raised = level < getConfig().raiseLevel;
    for (Map.Entry<Id, Integer> enchantment : pattern.enchantments().entrySet()) {
      int max = registries.enchantmentMaxLevel(enchantment.getKey());
      int value = max > 0 ? Math.min(max, enchantment.getValue()) : enchantment.getValue();
      if (!raised && max > 0 && value < max) {
        value++;
        raised = true;
      }
      item.setEnchantment(enchantment.getKey(), value);
    }
    return item;
  }

  /** The found item's enchantments without treasure enchantments and curses, in id order. */
  Map<Id, Integer> takeable(ItemRef item) {
    RegistryLookup registries = AdaptApi.platform().host().registries();
    Map<Id, Integer> kept = new TreeMap<>((Id a, Id b) -> a.toString().compareTo(b.toString()));
    for (Map.Entry<Id, Integer> enchantment : item.enchantments().entrySet()) {
      Id id = enchantment.getKey();
      if (!getConfig().excluded.contains(id.toString()) && !registries.isTagged(RegistryKind.ENCHANTMENT, TREASURE, id)
          && !registries.isTagged(RegistryKind.ENCHANTMENT, CURSE, id)) {
        kept.put(id, enchantment.getValue());
      }
    }
    return kept;
  }

  private void spend(PlayerRef player, Id type, int amount) {
    String kind = kind(type);
    List<Pattern> kept = read(player);
    for (int index = 0; index < kept.size(); index++) {
      Pattern pattern = kept.get(index);
      if (pattern.kind().equals(kind)) {
        int left = pattern.uses() - amount;
        if (left > 0) {
          kept.set(index, new Pattern(kind, pattern.enchantments(), left));
        } else {
          kept.remove(index);
        }
        write(player, kept);
        return;
      }
    }
  }

  @Nullable Pattern pattern(PlayerRef player, Id type) {
    String kind = kind(type);
    if (kind == null) {
      return null;
    }
    for (Pattern pattern : read(player)) {
      if (pattern.kind().equals(kind) && pattern.uses() > 0) {
        return pattern;
      }
    }
    return null;
  }

  List<Pattern> read(PlayerRef player) {
    List<Pattern> out = new ArrayList<>();
    for (String line : patterns.getOr(player, List::of)) {
      Pattern pattern = Pattern.decode(line);
      if (pattern != null) {
        out.add(pattern);
      }
    }
    return out;
  }

  private boolean write(PlayerRef player, List<Pattern> kept) {
    List<String> lines = new ArrayList<>();
    for (Pattern pattern : kept) {
      lines.add(pattern.encode());
    }
    return patterns.set(player, lines);
  }

  /** The craft cue at the hand, for the owner alone. */
  private void show(PlayerRef player, boolean craft) {
    Loc hand = FxAnchors.hand(player, Hand.MAIN_HAND);
    FxArgs args = FxArgs.builder().entity("viewer", player.uuid()).flag("craft", craft).build();
    cue(hand, new FxCue(CUE, args), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.only(player)
        .burst(Particles.ENCHANT, 8, 0.3D)
        .sound(craft ? Sounds.BLOCK_ENCHANTMENT_TABLE_USE : Sounds.ITEM_BOOK_PAGE_TURN, 0.5F, 1.2F));
  }

  /** Crafts a shift-click could make from the grid: the smallest stack among the filled cells. */
  private static int batches(List<ItemRef> matrix) {
    int least = Integer.MAX_VALUE;
    for (ItemRef cell : matrix) {
      if (cell != null && !cell.isEmpty() && !cell.type().isAir()) {
        least = Math.min(least, cell.amount());
      }
    }
    return least == Integer.MAX_VALUE ? 1 : least;
  }

  /** The gear kind of an item type, or null for items no pattern covers. */
  static @Nullable String kind(Id type) {
    String path = type.path();
    for (String kind : KINDS) {
      if (path.equals(kind) || path.endsWith("_" + kind)) {
        return kind;
      }
    }
    return null;
  }

  int uses(int level) {
    return Math.max(0, byLevel(getConfig().usesByLevel, level));
  }

  int slots(int level) {
    return Math.max(0, byLevel(getConfig().slotsByLevel, level));
  }

  private Text message(String key) {
    return Text.key(PairMessages.signatureKey(getSlot()) + "." + key);
  }

  /** A pattern: the gear kind, its enchantments and the crafts left. */
  record Pattern(String kind, Map<Id, Integer> enchantments, int uses) {
    String encode() {
      StringBuilder out = new StringBuilder(kind).append(';').append(uses).append(';');
      boolean first = true;
      for (Map.Entry<Id, Integer> enchantment : enchantments.entrySet()) {
        out.append(first ? "" : ",").append(enchantment.getKey()).append('=').append(enchantment.getValue());
        first = false;
      }
      return out.toString();
    }

    static @Nullable Pattern decode(String line) {
      String[] parts = line.split(";", -1);
      if (parts.length != 3) {
        return null;
      }
      Map<Id, Integer> enchantments = new TreeMap<>((Id a, Id b) -> a.toString().compareTo(b.toString()));
      try {
        for (String entry : parts[2].isEmpty() ? new String[0] : parts[2].split(",")) {
          String[] pair = entry.split("=");
          enchantments.put(Id.parse(pair[0]), Integer.parseInt(pair[1]));
        }
        return new Pattern(parts[0], enchantments, Integer.parseInt(parts[1]));
      } catch (RuntimeException ignored) {
        return null;
      }
    }
  }

  private final class PatternsPage implements AtlasGui.AtlasPage {
    @Override
    public Id icon() {
      return Id.minecraft("flower_banner_pattern");
    }

    @Override
    public @Nullable Text label(PlayerRef player) {
      return getActiveLevel(player) > 0 ? message("patterns") : null;
    }

    @Override
    public void open(PlayerRef player, Runnable back) {
      List<Pattern> kept = read(player);
      MenuSheet window = MenuSheet.plain(2);
      window.layout(MenuLayout.LIST).theme(Id.adapt("discovery"));
      window.title(message("patterns").resolve(player));
      for (int index = 0; index < kept.size() && index < MenuSheet.WIDTH; index++) {
        Pattern pattern = kept.get(index);
        MenuEntry entry = MenuEntry.of(Id.minecraft(icon(pattern.kind())))
            .name(TextFormat.WHITE + pattern.kind() + " (" + pattern.uses() + ")");
        for (Map.Entry<Id, Integer> enchantment : pattern.enchantments().entrySet()) {
          entry.lore(TextFormat.GRAY + enchantment.getKey().path() + " " + enchantment.getValue());
        }
        String kind = pattern.kind();
        window.set(MenuSheet.centeredPosition(index, Math.min(kept.size(), MenuSheet.WIDTH)), 0,
            entry.lore(TextFormat.GRAY + message("drop").resolve(player))
                .role(MenuRole.ENTRY)
                .on(ClickKind.RIGHT, (MenuClick click) -> {
                  List<Pattern> now = read(player);
                  now.removeIf((Pattern p) -> p.kind().equals(kind));
                  write(player, now);
                  open(player, back);
                }));
      }
      window.set(0, 1, MenuEntry.of(Id.minecraft("arrow"))
          .name(TextFormat.WHITE + message("back").resolve(player))
          .role(MenuRole.NAVIGATION)
          .on(ClickKind.LEFT, (MenuClick click) -> back.run()));
      AdaptApi.platform().menus().open(player, window.build());
    }

    private static String icon(String kind) {
      return kind.equals("bow") || kind.equals("crossbow") ? kind : "iron_" + kind;
    }
  }

  @ConfigDescription("Found gear gives its enchantments as a pattern, and gear of that kind you craft comes out enchanted the same way.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Crafts each pattern enchants at levels 1, 2 and 3.", impact = "Higher values get more enchanted crafts from one found piece.")
    int[] usesByLevel = {4, 6, 8};
    @ConfigDoc(value = "Patterns kept at once at levels 1, 2 and 3.", impact = "Higher values keep patterns for more kinds of gear.")
    int[] slotsByLevel = {2, 4, 6};
    @ConfigDoc(value = "Level from which one enchantment of a crafted piece is one level higher, never past its max.", impact = "Lower values raise enchantments sooner.")
    int raiseLevel = 3;
    @ConfigDoc(value = "Enchantments a pattern never takes: treasure enchantments and curses, for versions without the enchantment tags.", impact = "Adding one keeps it off crafted gear.")
    List<String> excluded = new ArrayList<>(List.of("minecraft:mending", "minecraft:frost_walker", "minecraft:soul_speed",
        "minecraft:swift_sneak", "minecraft:wind_burst", "minecraft:binding_curse", "minecraft:vanishing_curse"));
    @ConfigDoc(value = "Largest stored pattern list, in bytes.", impact = "Rarely needs changing.")
    int patternBytes = 4096;
  }
}
