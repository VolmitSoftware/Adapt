package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.adaptation.sword.SwordBladeLore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Pickaxes leading Enchanting, first ability: a table enchant that gives a pickaxe neither Fortune nor Silk Touch
 * binds some Fortune into it instead, stamped the first time it mines ore. Each ore spends one bound charge; the
 * binding holds only while the enchantments the table gave stay on the pickaxe.
 */
public final class BookBoundPick extends PairAbility<BookBoundPick.Config> {
  static final Id FORTUNE = Id.minecraft("fortune");
  static final Id SILK_TOUCH = Id.minecraft("silk_touch");
  static final DataKey<Integer> BOUND_FORTUNE = DataKey.adapt("book_bound_fortune", DataCodecs.INT);
  static final DataKey<Integer> BOUND_ORES = DataKey.adapt("book_bound_ores", DataCodecs.INT);
  static final DataKey<List<String>> BOUND_ENCHANTS = DataKey.adapt("book_bound_enchants", DataCodecs.STRING_LIST);
  private static final DataKey<String> LORE_KEY = DataKey.adapt("book_bound_lore", DataCodecs.STRING);
  private final Map<UUID, Pending> pending = playerState();

  public BookBoundPick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("writable_book"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.toRoman(byLevel(getConfig().fortuneCapByLevel, level)), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EnchantItemEvent e) {
    PlayerRef player = e.player();
    Map<Id, Integer> enchants = e.enchantsToAdd();
    if (getActiveLevel(player) <= 0 || !ItemKinds.isPickaxe(e.item()) || enchants.isEmpty()
        || enchants.containsKey(FORTUNE) || enchants.containsKey(SILK_TOUCH)) {
      return;
    }
    pending.put(player.uuid(), new Pending(e.item().type(), Map.copyOf(enchants), e.button()));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    ItemRef tool = player.inventory().mainHand();
    int level = getActiveLevel(player);
    if (level <= 0 || e.items().isEmpty() || !PickaxeVein.isOre(e.brokenState().type()) || !ItemKinds.isPickaxe(tool)
        || tool.enchantments().containsKey(SILK_TOUCH) || tool.enchantments().containsKey(FORTUNE)) {
      return;
    }
    if (!tool.data().has(BOUND_ORES) && bind(player, tool, level)) {
      player.inventory().setMainHand(tool);
    }
    if (!tool.data().has(BOUND_ORES)) {
      return;
    }
    if (!stillCarries(tool)) {
      unbind(tool);
      player.inventory().setMainHand(tool);
      return;
    }
    fire(player, null, e.block().center(), Mutations.farmed(e.block()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockDropItemEvent e = context(BlockDropItemEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    ItemRef tool = player.inventory().mainHand();
    DataHolder data = tool.data();
    int fortune = Math.min(data.getOrDefault(BOUND_FORTUNE, 0), byLevel(getConfig().fortuneCapByLevel, use.level()));
    boolean landed = fortune(e, fortune);
    int left = data.getOrDefault(BOUND_ORES, 0) - 1;
    if (left <= 0) {
      unbind(tool);
    } else {
      data.set(BOUND_ORES, left);
      lore(tool, data.getOrDefault(BOUND_FORTUNE, 0), left);
    }
    player.inventory().setMainHand(tool);
    if (!landed) {
      return Outcome.MISSED;
    }
    cue(e.block().center(), new FxCue(PickaxesDeclarations.CUE_BOOK_GLINT, FxArgs.EMPTY), FxPriority.TRAIL,
        FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback.particle(Particles.ENCHANT, 10, 0, 0, 0, 0.4D, 0.4D));
    return Outcome.INSTANT;
  }

  /** Stamps the player's waiting table enchant onto {@code tool} when it is the pickaxe that enchant went on. */
  private boolean bind(PlayerRef player, ItemRef tool, int level) {
    Pending offer = pending.get(player.uuid());
    if (offer == null || !offer.type().equals(tool.type()) || !carries(tool, offer.enchants())) {
      return false;
    }
    pending.remove(player.uuid());
    int rows = offer.button() + 1;
    int fortune = Math.min(rows, byLevel(getConfig().fortuneCapByLevel, level));
    int ores = byLevel(getConfig().oresPerLevelByLevel, level) * rows;
    List<String> stamped = new ArrayList<>();
    offer.enchants().forEach((Id enchant, Integer enchantLevel) -> stamped.add(enchant + "=" + enchantLevel));
    DataHolder data = tool.data();
    data.set(BOUND_FORTUNE, fortune);
    data.set(BOUND_ORES, ores);
    data.set(BOUND_ENCHANTS, stamped);
    lore(tool, fortune, ores);
    return true;
  }

  /** Whether {@code tool} still carries every enchantment its binding was stamped with, at the stamped level. */
  private static boolean stillCarries(ItemRef tool) {
    Map<Id, Integer> stamped = new HashMap<>();
    for (String entry : tool.data().getOrDefault(BOUND_ENCHANTS, List.of())) {
      int split = entry.lastIndexOf('=');
      if (split <= 0) {
        return false;
      }
      stamped.put(Id.parse(entry.substring(0, split)), Integer.parseInt(entry.substring(split + 1)));
    }
    return !stamped.isEmpty() && carries(tool, stamped);
  }

  private static boolean carries(ItemRef tool, Map<Id, Integer> enchants) {
    for (Map.Entry<Id, Integer> enchant : enchants.entrySet()) {
      if (tool.enchantmentLevel(enchant.getKey()) != enchant.getValue()) {
        return false;
      }
    }
    return true;
  }

  private void lore(ItemRef tool, int fortune, int ores) {
    SwordBladeLore.replace(tool, LORE_KEY, null, TextFormat.GRAY + Text.key(PairMessages.signatureKey(getSlot())
        + ".bound").with("fortune", Format.toRoman(fortune)).with("ores", ores).resolve());
  }

  private static void unbind(ItemRef tool) {
    DataHolder data = tool.data();
    data.remove(BOUND_FORTUNE);
    data.remove(BOUND_ORES);
    data.remove(BOUND_ENCHANTS);
    SwordBladeLore.replace(tool, LORE_KEY, null, null);
  }

  private static boolean fortune(BlockDropItemEvent e, int level) {
    if (level <= 0) {
      return false;
    }
    int bonus = Math.max(0, ThreadLocalRandom.current().nextInt(level + 2) - 1);
    if (bonus <= 0) {
      return false;
    }
    boolean grew = false;
    for (ItemEntityRef entity : e.items()) {
      ItemRef stack = entity.item();
      if (stack.type().equals(e.brokenState().type())) {
        continue;
      }
      entity.setItem(stack.copyWithAmount(Math.min(stack.maxStackSize(), stack.amount() * (bonus + 1))));
      grew = true;
    }
    return grew;
  }

  /** A table enchant that rolled no Fortune, waiting for the pickaxe it went on to mine ore. */
  private record Pending(Id type, Map<Id, Integer> enchants, int button) {
  }

  @ConfigDescription("A table enchant without Fortune or Silk Touch binds Fortune into the pickaxe for a number of ores.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Highest Fortune level bound at levels 1, 2 and 3.", impact = "Higher values let top-row enchants bind stronger Fortune.")
    int[] fortuneCapByLevel = {1, 2, 3};
    @ConfigDoc(value = "Ores bound per level the table offer cost, at levels 1, 2 and 3.", impact = "Higher values make a binding last longer.")
    int[] oresPerLevelByLevel = {48, 72, 96};
  }
}
