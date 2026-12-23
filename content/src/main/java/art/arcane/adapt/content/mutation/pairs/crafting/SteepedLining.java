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
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.sword.SwordBladeLore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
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
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Crafting leading Brewing, third ability: an armor piece crafted with a beneficial potion is steeped in it. While worn
 * it gives that effect continuously from a store that only drains while the piece is worn.
 */
public final class SteepedLining extends PairAbility<SteepedLining.Config> {
  static final Id RECIPE = Id.adapt("crafting-steeped-lining");
  private static final DataKey<String> STEEPED = DataKey.adapt("steeped_store", DataCodecs.STRING);
  private static final DataKey<String> LORE = DataKey.adapt("steeped_store_lore", DataCodecs.STRING);
  private static final Id POTION = Id.minecraft("potion");
  private static final List<EquipmentSlot> WORN = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);
  private static final double[] HEIGHTS = {1.7D, 1.3D, 0.8D, 0.2D};
  private static final String[] ROMAN = {"I", "II", "III", "IV", "V"};
  private static final long TICK_MILLIS = 2000L;
  private static final long TICK_LENGTH = 50L;

  private final Set<Id> armor = new LinkedHashSet<>();
  /** Per player: when the pieces were last drained, and how many passes since the last drift. */
  private final Map<UUID, long[]> passes = playerState();

  public SteepedLining(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_chestplate"));
    setInterval(TICK_MILLIS);
    for (String material : List.of("leather", "chainmail", "iron", "golden", "diamond", "netherite")) {
      for (String piece : List.of("helmet", "chestplate", "leggings", "boots")) {
        armor.add(Id.minecraft(material + "_" + piece));
      }
    }
    registerRecipe(RecipeSpec.shapeless(RECIPE, List.of(new Ingredient.AnyOf(armor), Ingredient.of(POTION)),
        AdaptApi.platform().host().items().create(Id.minecraft("leather_chestplate"), 1)));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().storeMultiplierByLevel, level)), 1);
    statLore(v, Format.f(getConfig().maxPotionsStored), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    passes.clear();
    super.unregister();
  }

  /** Infused Gear takes the same grid, so the server may have matched its recipe instead of this one. */
  private boolean mine(@Nullable Id recipe, PlayerRef player, List<ItemRef> matrix) {
    return RECIPE.equals(recipe) || (recipe != null && getActiveLevel(player) > 0 && steeps(matrix));
  }

  /** Whether the grid holds one piece of armor beside one potion and nothing else. */
  private boolean steeps(List<ItemRef> matrix) {
    int pieces = 0;
    int potions = 0;
    int filled = 0;
    for (ItemRef cell : matrix) {
      if (cell == null || cell.isEmpty()) {
        continue;
      }
      filled++;
      pieces += armor.contains(cell.type()) ? 1 : 0;
      potions += POTION.equals(cell.type()) ? 1 : 0;
    }
    return filled == 2 && pieces == 1 && potions == 1;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    if (mine(e.recipeKey(), e.player(), e.matrix())) {
      int level = getActiveLevel(e.player());
      ItemRef steeped = level > 0 ? steeped(e.matrix(), level) : null;
      e.setResult(steeped == null ? AdaptApi.platform().host().items().empty() : steeped);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(CraftItemEvent e) {
    if (mine(e.recipeKey(), e.player(), e.matrix()) && steeped(e.matrix(), 1) != null
        && (!Refunds.takes(e) || !fire(e.player(), null, e.player().location(), false, e))) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    CraftItemEvent craft = context(CraftItemEvent.class);
    ItemRef steeped = craft == null ? null : steeped(craft.matrix(), use.level());
    if (steeped == null) {
      return Outcome.MISSED;
    }
    craft.setCurrentItem(steeped);
    Store store = Store.read(steeped.data().get(STEEPED));
    play(use.player(), "steep", Refunds.bench(use.player()), BrewFx.color(store == null ? Id.minecraft("speed") : store.type()), 0);
    return Outcome.QUIET;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> wear(player));
      }
    }
  }

  /** Drains and renews every steeped piece {@code player} wears, once per effect type. */
  private void wear(PlayerRef player) {
    if (getActiveLevel(player) <= 0) {
      passes.remove(player.uuid());
      return;
    }
    long now = System.currentTimeMillis();
    long[] state = passes.computeIfAbsent(player.uuid(), (UUID id) -> new long[]{now - TICK_MILLIS, 0L});
    int elapsed = (int) Math.min(2L * TICK_MILLIS, Math.max(0L, now - state[0])) / (int) TICK_LENGTH;
    state[0] = now;
    state[1]++;
    boolean drift = state[1] % getConfig().driftEveryPasses == 0;
    Set<Id> given = new HashSet<>();
    for (int index = 0; index < WORN.size(); index++) {
      ItemRef piece = player.inventory().armor(WORN.get(index));
      Store store = piece == null || piece.isEmpty() ? null : Store.read(piece.data().get(STEEPED));
      if (store == null || !given.add(store.type())) {
        continue;
      }
      renew(player, store);
      ItemRef drained = piece.copy();
      write(drained, store.drained(elapsed));
      player.inventory().setArmor(WORN.get(index), drained);
      if (drift) {
        play(player, "drift", player.location().add(0D, HEIGHTS[index], 0D), BrewFx.color(store.type()), index);
      }
    }
  }

  /** Re-adds the effect with a long length once it runs under the renewal mark. */
  private void renew(PlayerRef player, Store store) {
    EffectInstance current = player.effect(store.type());
    if (current != null && (current.isInfinite() || current.amplifier() > store.amplifier()
        || (current.amplifier() == store.amplifier() && current.durationTicks() >= getConfig().renewBelowTicks))) {
      return;
    }
    player.addEffect(EffectInstance.of(store.type(), Math.min(store.ticks(), getConfig().applyTicks), store.amplifier())
        .withParticles(true));
  }

  /** The armor in {@code matrix} steeped in the potion beside it at {@code level}, or null when the table refuses it. */
  @Nullable ItemRef steeped(List<ItemRef> matrix, int level) {
    ItemRef armor = null;
    ItemRef potion = null;
    for (ItemRef cell : matrix) {
      if (cell == null || cell.isEmpty()) {
        continue;
      }
      if (POTION.equals(cell.type())) {
        potion = cell;
      } else if (Armor.is(cell)) {
        armor = cell;
      }
    }
    EffectInstance effect = potion == null ? null : single(potion);
    if (armor == null || effect == null || !allowed(effect)) {
      return null;
    }
    int per = (int) Math.min(Integer.MAX_VALUE, Math.round(effect.durationTicks() * byLevel(getConfig().storeMultiplierByLevel, level)));
    long cap = (long) per * getConfig().maxPotionsStored;
    Store held = Store.read(armor.data().get(STEEPED));
    if (held != null && (!held.type().equals(effect.type()) || held.amplifier() != effect.amplifier() || held.ticks() >= cap)) {
      return null;
    }
    ItemRef steeped = armor.copyWithAmount(1);
    long total = Math.min(cap, (held == null ? 0L : held.ticks()) + per);
    write(steeped, new Store(effect.type(), effect.amplifier(), (int) total));
    return steeped;
  }

  /** The potion's one effect, or null when it has none or several. */
  private static @Nullable EffectInstance single(ItemRef potion) {
    List<EffectInstance> effects = FoodMarks.effects(potion);
    return effects.size() == 1 && !effects.getFirst().isInfinite() ? effects.getFirst() : null;
  }

  /** Whether the allow list steeps {@code effect} at its level. */
  private boolean allowed(EffectInstance effect) {
    for (String entry : getConfig().allowed) {
      int split = entry.indexOf(':');
      if (split > 0 && effect.type().path().equals(entry.substring(0, split)) && Id.MINECRAFT.equals(effect.type().namespace())) {
        try {
          return effect.amplifier() + 1 <= Integer.parseInt(entry.substring(split + 1).trim());
        } catch (NumberFormatException malformed) {
          return false;
        }
      }
    }
    return false;
  }

  /** Writes {@code store} and its lore line onto {@code piece}; a spent store makes the piece plain again. */
  private void write(ItemRef piece, @Nullable Store store) {
    if (store == null || store.ticks() <= 0) {
      piece.data().remove(STEEPED);
      SwordBladeLore.replace(piece, LORE, null, null);
      return;
    }
    piece.data().set(STEEPED, store.write());
    String name = store.type().path().replace('_', ' ');
    String shown = Character.toUpperCase(name.charAt(0)) + name.substring(1);
    String level = ROMAN[Math.min(ROMAN.length - 1, store.amplifier())];
    String mark = Text.key(PairMessages.signatureKey(getSlot()) + ".mark").with("effect", shown + " " + level)
        .with("minutes", Math.max(1, (store.ticks() + 1199) / 1200)).resolve();
    SwordBladeLore.replace(piece, LORE, null, TextFormat.AQUA + mark);
  }

  private void play(PlayerRef player, String kind, Loc at, Rgb color, int slot) {
    boolean steep = "steep".equals(kind);
    FxArgs args = FxArgs.builder().text("kind", kind).color("potion", color).integer("slot", slot).build();
    cue(at, new FxCue(CraftingPairCues.STEEPED_LINING, args), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          fx.dustBurst(color, steep ? 8 : 3, steep ? 0.3D : 0.2D, 0.7F);
          if (steep) {
            fx.sound(Id.minecraft("block.brewing_stand.brew"), 0.6F, 1.2F);
          }
        });
    if (steep) {
      GuardFx.packCard(this, at, player, PackLook.EDGE_RING, color, getConfig().packRingSize,
          Quat.axisAngle(1F, 0F, 0F, (float) (Math.PI / 2D)), getConfig().packRingTicks, (PlayerRef viewer) -> true);
    } else {
      GuardFx.packDrop(this, at, player, PackLook.FRAGMENT, color, 2, 0.08D, Vec3.UP, -0.4D, 10);
    }
  }

  /** The effect a piece is steeped in, its level index and the ticks left in its store. */
  private record Store(Id type, int amplifier, int ticks) {
    Store drained(int elapsed) {
      return new Store(type, amplifier, ticks - elapsed);
    }

    String write() {
      return type + ";" + amplifier + ";" + ticks;
    }

    static @Nullable Store read(@Nullable String text) {
      EffectInstance effect = FoodMarks.read(text);
      return effect == null ? null : new Store(effect.type(), effect.amplifier(), effect.durationTicks());
    }
  }

  @ConfigDescription("Armor crafted with a beneficial potion is steeped in it and gives its effect while worn, from a store that drains only while worn.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Times the potion's full length one potion adds to a piece's store at levels 1, 2 and 3.", impact = "Higher values make each potion last longer.")
    double[] storeMultiplierByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Most potions' worth of store one piece holds.", impact = "Higher values let a piece be topped up further.")
    int maxPotionsStored = 3;
    @ConfigDoc(value = "Effects that can be steeped, each as a name and the highest level, such as speed:2.", impact = "Effects not listed are refused at the table.")
    List<String> allowed = new ArrayList<>(List.of("speed:2", "haste:2", "strength:2", "jump_boost:2", "night_vision:1",
        "water_breathing:1", "fire_resistance:1", "slow_falling:1", "luck:2", "resistance:1", "regeneration:1"));
    @ConfigDoc(value = "Most ticks one renewal gives the effect.", impact = "Higher values renew less often.")
    int applyTicks = 600;
    @ConfigDoc(value = "Ticks left on the effect under which it is renewed.", impact = "Higher values renew earlier.")
    int renewBelowTicks = 200;
    @ConfigDoc(value = "Passes between two drifts of colour from a steeped piece; a pass is two seconds.", impact = "Higher values draw the drift less often.")
    int driftEveryPasses = 2;
    @ConfigDoc(value = "Size of the pack ring drawn when a piece is steeped, in blocks.", impact = "Higher values draw a wider ring.")
    double packRingSize = 0.9D;
    @ConfigDoc(value = "Ticks the pack ring stays.", impact = "Higher values keep the ring longer.")
    int packRingTicks = 8;
  }
}
