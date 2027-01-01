package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.adaptation.sword.SwordBladeLore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Brewing leading Crafting, first ability: a piece of armor (or, from level 2, a tool or weapon) crafted with
 * helpful drinkable potions you brewed carries their lasting effects. Whoever wears the armor or holds the tool gets
 * them, refreshed every second, while the piece's charge drains in real time.
 */
public final class InfusedGear extends PairAbility<InfusedGear.Config> {
  static final Id ONE_BOTTLE = Id.adapt("brewing-infused-gear-one");
  static final Id TWO_BOTTLES = Id.adapt("brewing-infused-gear-two");
  static final DataKey<String> INFUSION = DataKey.adapt("infusion", DataCodecs.STRING);
  private static final DataKey<String> LORE = DataKey.adapt("infusion_lore", DataCodecs.STRING);
  private static final Id POTION = Id.minecraft("potion");
  private static final List<EquipmentSlot> EQUIPPED = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET, EquipmentSlot.MAIN_HAND);
  private static final String[] ROMAN = {"I", "II", "III", "IV", "V"};
  private static final long PASS_MILLIS = 1000L;
  private static final int PASS_TICKS = 20;
  private static final int TICKS_PER_MINUTE = 1200;

  public InfusedGear(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_chestplate"));
    setInterval(PASS_MILLIS);
    Set<Id> gear = gearTypes();
    ItemRef shown = AdaptApi.platform().host().items().create(Id.minecraft("chainmail_chestplate"), 1);
    registerRecipe(RecipeSpec.shapeless(ONE_BOTTLE, List.of(new Ingredient.AnyOf(gear), Ingredient.of(POTION)), shown));
    registerRecipe(RecipeSpec.shapeless(TWO_BOTTLES, List.of(new Ingredient.AnyOf(gear), Ingredient.of(POTION),
        Ingredient.of(POTION)), shown.copy()));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().minutesPerBottleByLevel, level)), 1);
    statLore(v, Text.key(PairMessages.signatureKey(getSlot()) + (level >= getConfig().toolsFromLevel ? ".pieces_all"
        : ".pieces_armor")).resolve(), 2);
  }

  /** Runs first, so another ability whose recipe fits the same grid can still fill in its own piece. */
  @Handle(priority = EventPriority.LOWEST)
  public void hide(PrepareItemCraftEvent e) {
    if ((ONE_BOTTLE.equals(e.recipeKey()) || TWO_BOTTLES.equals(e.recipeKey())) && getActiveLevel(e.player()) <= 0) {
      e.setResult(AdaptApi.platform().host().items().empty());
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareItemCraftEvent e) {
    int level = getActiveLevel(e.player());
    boolean mine = ONE_BOTTLE.equals(e.recipeKey()) || TWO_BOTTLES.equals(e.recipeKey());
    if (level > 0 && grid(e.matrix()) != null) {
      ItemRef infused = infuse(e.player(), e.matrix(), level);
      e.setResult(infused == null ? AdaptApi.platform().host().items().empty() : infused);
    } else if (mine && level > 0) {
      e.setResult(AdaptApi.platform().host().items().empty());
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  @ReceiveCancelledEvents
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    boolean mine = ONE_BOTTLE.equals(e.recipeKey()) || TWO_BOTTLES.equals(e.recipeKey());
    if (level <= 0) {
      // The recipe gate refuses the craft, or hands the grid to another ability's recipe that fits it.
      return;
    }
    if (grid(e.matrix()) == null) {
      if (mine) {
        e.setCancelled(true);
      }
      return;
    }
    if (infuse(player, e.matrix(), level) == null) {
      e.setCancelled(true);
      return;
    }
    e.setCancelled(false);
    if (!fire(player, null, player.location(), false, e)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    CraftItemEvent craft = context(CraftItemEvent.class);
    ItemRef infused = craft == null ? null : infuse(use.player(), craft.matrix(), use.level());
    if (infused == null) {
      return Outcome.MISSED;
    }
    craft.setCurrentItem(infused);
    Infusion infusion = Infusion.read(infused.data().get(INFUSION));
    play(use.player(), "infuse", FxAnchors.hand(use.player(), Hand.MAIN_HAND), color(infusion));
    return Outcome.QUIET;
  }

  @Override
  public void onTick() {
    // Anyone can borrow a piece, and equipment change events are unavailable on older Bukkit servers.
    for (PlayerRef player : AdaptApi.platform().host().onlinePlayers()) {
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> {
          // A callback queued before the player quit must not drain the pieces they left with.
          if (player.isOnline()) {
            wear(player);
          }
        });
      }
    }
  }

  /** Drains every infused piece {@code player} wears or holds and gives the strongest of each effect once. */
  void wear(PlayerRef player) {
    PlayerInventoryRef inventory = player.inventory();
    Map<Id, Integer> strongest = null;
    for (EquipmentSlot slot : EQUIPPED) {
      boolean held = slot == EquipmentSlot.MAIN_HAND;
      ItemRef piece = held ? inventory.mainHand() : inventory.armor(slot);
      if (piece == null || piece.isEmpty()) {
        continue;
      }
      String stored = piece.data().get(INFUSION);
      if (stored == null || (held && Armor.is(piece))) {
        continue;
      }
      Infusion infusion = Infusion.read(stored);
      if (infusion == null) {
        continue;
      }
      if (strongest == null) {
        strongest = new LinkedHashMap<>();
      }
      ItemRef drained = drain(player, piece, infusion, strongest);
      if (held) {
        inventory.setMainHand(drained);
      } else {
        inventory.setArmor(slot, drained);
      }
    }
    if (strongest != null) {
      strongest.forEach((Id type, Integer amplifier) -> give(player, type, amplifier));
    }
  }

  /** The piece one pass later, adding its effects to {@code strongest}. */
  private ItemRef drain(PlayerRef wearer, ItemRef piece, Infusion infusion, Map<Id, Integer> strongest) {
    List<Charge> left = new ArrayList<>(infusion.charges().size());
    boolean relabel = false;
    for (Charge charge : infusion.charges()) {
      strongest.merge(charge.type(), charge.amplifier(), Math::max);
      if (charge.ticks() > PASS_TICKS) {
        Charge next = new Charge(charge.type(), charge.amplifier(), charge.ticks() - PASS_TICKS);
        left.add(next);
        relabel |= minutes(next) != minutes(charge);
      } else {
        relabel = true;
      }
    }
    ItemRef drained = piece.copy();
    if (left.isEmpty()) {
      write(drained, null);
      play(wearer, "spent", wearer.location(), color(infusion));
    } else if (relabel) {
      write(drained, new Infusion(infusion.crafter(), left));
    } else {
      // The glint and the lore change only with a shown minute, and each edit copies the item's meta on Bukkit.
      drained.data().set(INFUSION, new Infusion(infusion.crafter(), left).write());
    }
    return drained;
  }

  /** The minutes of {@code charge} the lore line shows. */
  private static int minutes(Charge charge) {
    return Math.max(1, (charge.ticks() + TICKS_PER_MINUTE - 1) / TICKS_PER_MINUTE);
  }

  /** Gives {@code type} at {@code amplifier} for one refresh unless something stronger or longer already runs. */
  private void give(PlayerRef player, Id type, int amplifier) {
    EffectInstance current = player.effect(type);
    int ticks = getConfig().refreshTicks;
    if (current != null && (current.isInfinite() || current.amplifier() > amplifier
        || (current.amplifier() == amplifier && current.durationTicks() > ticks))) {
      return;
    }
    player.addEffect(EffectInstance.of(type, ticks, amplifier).withAmbient(true).withParticles(true));
  }

  /** The grid's one gear piece and its drinkable potions, or null when the grid holds anything else. */
  private static @Nullable Grid grid(List<ItemRef> matrix) {
    ItemRef gear = null;
    List<ItemRef> potions = new ArrayList<>();
    for (ItemRef cell : matrix) {
      if (cell == null || cell.isEmpty()) {
        continue;
      }
      if (POTION.equals(cell.type())) {
        potions.add(cell);
      } else if (gear == null && (Armor.is(cell) || holdable(cell))) {
        gear = cell;
      } else {
        return null;
      }
    }
    return gear == null || potions.isEmpty() ? null : new Grid(gear, potions);
  }

  /** The gear in {@code matrix} infused with the potions beside it at {@code level}, or null when the table refuses it. */
  @Nullable ItemRef infuse(PlayerRef crafter, List<ItemRef> matrix, int level) {
    Grid grid = grid(matrix);
    Config config = getConfig();
    if (grid == null || grid.potions().size() > config.maxBottles || grid.gear().amount() != 1
        || (!Armor.is(grid.gear()) && level < config.toolsFromLevel)) {
      return null;
    }
    int perBottle = byLevel(config.minutesPerBottleByLevel, level) * TICKS_PER_MINUTE;
    long cap = (long) perBottle * config.maxBottles;
    Infusion held = Infusion.read(grid.gear().data().get(INFUSION));
    Map<Id, Charge> charges = new LinkedHashMap<>();
    if (held != null) {
      held.charges().forEach((Charge charge) -> charges.put(charge.type(), charge));
    }
    boolean added = false;
    for (ItemRef potion : grid.potions()) {
      List<EffectInstance> effects = Brews.effects(potion);
      if (!Brews.brewedBy(potion, crafter) || BrewingDoses.opened(potion) || effects.isEmpty()) {
        return null;
      }
      for (EffectInstance effect : effects) {
        Charge before = charges.get(effect.type());
        if (!Brews.beneficial(effect.type()) || Brews.instant(effect.type()) || effect.isInfinite()
            || (before != null && before.amplifier() != effect.amplifier())) {
          return null;
        }
        int ticks = before == null ? 0 : before.ticks();
        int after = (int) Math.min(cap, (long) ticks + perBottle);
        added |= after > ticks;
        charges.put(effect.type(), new Charge(effect.type(), effect.amplifier(), after));
      }
    }
    int kinds = level >= config.dualEffectFromLevel ? 2 : 1;
    if (!added || charges.size() > kinds) {
      return null;
    }
    ItemRef infused = grid.gear().copyWithAmount(1);
    write(infused, new Infusion(crafter.uuid().toString(), List.copyOf(charges.values())));
    return infused;
  }

  /** Writes {@code infusion}, its lore line and its glint onto {@code piece}; null makes the piece plain again. */
  private void write(ItemRef piece, @Nullable Infusion infusion) {
    if (infusion == null) {
      piece.data().remove(INFUSION);
      piece.setGlintOverride(null);
      SwordBladeLore.replace(piece, LORE, null, null);
      return;
    }
    piece.data().set(INFUSION, infusion.write());
    piece.setGlintOverride(true);
    List<String> shown = new ArrayList<>(infusion.charges().size());
    for (Charge charge : infusion.charges()) {
      String name = charge.type().path().replace('_', ' ');
      String level = ROMAN[Math.min(ROMAN.length - 1, Math.max(0, charge.amplifier()))];
      shown.add(Text.key(PairMessages.signatureKey(getSlot()) + ".mark")
          .with("effect", Character.toUpperCase(name.charAt(0)) + name.substring(1) + " " + level)
          .with("minutes", minutes(charge)).resolve());
    }
    SwordBladeLore.replace(piece, LORE, null, TextFormat.AQUA + String.join(", ", shown));
  }

  private void play(PlayerRef player, String kind, Loc at, Rgb color) {
    boolean infuse = "infuse".equals(kind);
    FxArgs args = FxArgs.builder().text("kind", kind).color("potion", color).build();
    cue(at, new FxCue(BrewingDeclarations.Cues.INFUSED_GEAR, args), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          fx.dustBurst(color, infuse ? 8 : 4, infuse ? 0.25D : 0.4D, 0.7F);
          fx.sound(Id.minecraft("block.brewing_stand.brew"), infuse ? 0.6F : 0.35F, infuse ? 1.2F : 0.8F);
        });
    if (infuse) {
      GuardFx.packCard(this, at, player, PackLook.EDGE_RING, color, getConfig().packRingSize,
          Quat.axisAngle(1F, 0F, 0F, (float) (Math.PI / 2D)), getConfig().packRingTicks, (PlayerRef viewer) -> true);
    }
  }

  private static Rgb color(@Nullable Infusion infusion) {
    return infusion == null || infusion.charges().isEmpty() ? BrewFx.color(Id.minecraft("speed"))
        : BrewFx.color(infusion.charges().getFirst().type());
  }

  private static boolean holdable(ItemRef item) {
    Id type = item.type();
    return ItemKinds.isTool(item) || Id.minecraft("bow").equals(type) || Id.minecraft("crossbow").equals(type);
  }

  private static Set<Id> gearTypes() {
    Set<Id> gear = new LinkedHashSet<>();
    for (String material : List.of("leather", "chainmail", "copper", "iron", "golden", "diamond", "netherite")) {
      for (String piece : List.of("helmet", "chestplate", "leggings", "boots")) {
        gear.add(Id.minecraft(material + "_" + piece));
      }
    }
    gear.add(Id.minecraft("turtle_helmet"));
    for (String material : List.of("wooden", "stone", "copper", "iron", "golden", "diamond", "netherite")) {
      for (String kind : List.of("sword", "pickaxe", "axe", "shovel", "hoe", "spear")) {
        gear.add(Id.minecraft(material + "_" + kind));
      }
    }
    gear.addAll(List.of(Id.minecraft("mace"), Id.minecraft("trident"), Id.minecraft("bow"), Id.minecraft("crossbow")));
    gear.removeIf((Id type) -> !AdaptApi.platform().host().items().isItem(type));
    return gear;
  }

  private record Grid(ItemRef gear, List<ItemRef> potions) {
  }

  /** One stored effect, its level index and the ticks of charge it has left. */
  record Charge(Id type, int amplifier, int ticks) {
  }

  /** Every effect a piece carries and who infused it, kept as one string on the item. */
  record Infusion(String crafter, List<Charge> charges) {
    String write() {
      StringBuilder text = new StringBuilder(crafter);
      for (Charge charge : charges) {
        text.append('|').append(charge.type()).append(';').append(charge.amplifier()).append(';').append(charge.ticks());
      }
      return text.toString();
    }

    static @Nullable Infusion read(@Nullable String text) {
      if (text == null || text.isEmpty()) {
        return null;
      }
      String[] parts = text.split("\\|");
      List<Charge> charges = new ArrayList<>(parts.length - 1);
      try {
        for (int index = 1; index < parts.length; index++) {
          String[] fields = parts[index].split(";");
          Id type = fields.length == 3 ? Id.tryParse(fields[0]) : null;
          if (type == null) {
            return null;
          }
          charges.add(new Charge(type, Integer.parseInt(fields[1]), Integer.parseInt(fields[2])));
        }
      } catch (NumberFormatException malformed) {
        return null;
      }
      return charges.isEmpty() ? null : new Infusion(parts[0], List.copyOf(charges));
    }
  }

  @ConfigDescription("Armor, tools and weapons crafted with helpful potions you brewed give their effects while worn or held, until their charge runs out.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Minutes of charge one bottle adds at levels 1, 2 and 3, whatever its brewed length.", impact = "Higher values keep infused gear going longer.")
    int[] minutesPerBottleByLevel = {10, 20, 30};
    @ConfigDoc(value = "Most bottles' worth of charge one effect on a piece holds.", impact = "Higher values let a piece be topped up further.")
    int maxBottles = 2;
    @ConfigDoc(value = "Level from which tools and weapons take an infusion; armor always can.", impact = "Lower values open held gear sooner.")
    int toolsFromLevel = 2;
    @ConfigDoc(value = "Level from which one piece carries two different effects.", impact = "Lower values allow dual infusions sooner.")
    int dualEffectFromLevel = 3;
    @ConfigDoc(value = "Ticks each refresh gives the effect; the refresh runs every second.", impact = "Higher values leave the effect on longer after the piece comes off.")
    int refreshTicks = 40;
    @ConfigDoc(value = "Size of the pack ring drawn when a piece is infused, in blocks.", impact = "Higher values draw a wider ring.")
    double packRingSize = 0.8D;
    @ConfigDoc(value = "Ticks the pack ring stays.", impact = "Higher values keep the ring longer.")
    int packRingTicks = 8;
  }
}
