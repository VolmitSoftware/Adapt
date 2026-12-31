package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.sword.SwordBladeLore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Crafting leading Brewing, second ability: a melee weapon crafted with a harmful potion is coated with it. For a
 * number of landed hits each blow gives the target the potion's harmful effects, and Instant Harming adds magic damage.
 */
public final class LacedSteel extends PairAbility<LacedSteel.Config> {
  static final Id RECIPE = Id.adapt("crafting-laced-steel");
  private static final DataKey<String> COATING = DataKey.adapt("laced_steel", DataCodecs.STRING);
  private static final DataKey<String> LORE = DataKey.adapt("laced_steel_lore", DataCodecs.STRING);
  private static final Set<Id> POTIONS = Set.of(Id.minecraft("potion"), Id.minecraft("splash_potion"),
      Id.minecraft("lingering_potion"));
  private static final Id MAGIC = Id.minecraft("magic");
  private static final Id WITHER = Id.minecraft("wither");
  private static final Id ARMOR_STAND = Id.minecraft("armor_stand");
  private static final double DRIP_LIFT = 0.3D;

  private final Set<Id> weapons = new LinkedHashSet<>();
  private final Map<UUID, Long> harmed = playerState();

  public LacedSteel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
    for (String material : List.of("wooden", "stone", "copper", "iron", "golden", "diamond", "netherite")) {
      for (String kind : List.of("sword", "axe", "spear")) {
        weapons.add(Id.minecraft(material + "_" + kind));
      }
    }
    weapons.add(Id.minecraft("mace"));
    weapons.add(Id.minecraft("trident"));
    weapons.removeIf((Id weapon) -> !AdaptApi.platform().host().items().isItem(weapon));
    registerRecipe(RecipeSpec.shapeless(RECIPE, List.of(new Ingredient.AnyOf(weapons), new Ingredient.AnyOf(POTIONS)),
        AdaptApi.platform().host().items().create(Id.minecraft("iron_sword"), 1)));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().hitsByLevel, level)), 1);
    statLore(v, Format.pc(byLevel(getConfig().durationShareByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().harmingDamageByLevel, level)), 3);
  }

  @Override
  public void unregister() {
    harmed.clear();
    super.unregister();
  }

  /** Infused Gear takes the same grid, so the server may have matched its recipe instead of this one. */
  private boolean mine(@Nullable Id recipe, PlayerRef player, List<ItemRef> matrix) {
    return RECIPE.equals(recipe) || (recipe != null && getActiveLevel(player) > 0 && coats(matrix));
  }

  /** Whether the grid holds one weapon beside one potion and nothing else. */
  private boolean coats(List<ItemRef> matrix) {
    int blades = 0;
    int potions = 0;
    int filled = 0;
    for (ItemRef cell : matrix) {
      if (cell == null || cell.isEmpty()) {
        continue;
      }
      filled++;
      blades += weapons.contains(cell.type()) ? 1 : 0;
      potions += POTIONS.contains(cell.type()) ? 1 : 0;
    }
    return filled == 2 && blades == 1 && potions == 1;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    if (mine(e.recipeKey(), e.player(), e.matrix())) {
      int level = getActiveLevel(e.player());
      ItemRef coated = level > 0 ? coated(e.matrix(), level) : null;
      e.setResult(coated == null ? AdaptApi.platform().host().items().empty() : coated);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(CraftItemEvent e) {
    if (mine(e.recipeKey(), e.player(), e.matrix()) && coated(e.matrix(), 1) != null
        && (!Refunds.takes(e) || !fire(e.player(), null, e.player().location(), false, e))) {
      e.setCancelled(true);
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext blow = resolveMeleeContext(e, ItemKinds::isMelee);
    if (blow == null) {
      return;
    }
    Coating coating = Coating.read(blow.mainHand().data().get(COATING));
    LivingRef target = blow.target();
    if (coating == null || ARMOR_STAND.equals(target.type()) || Mutations.farmed(blow.attacker(), target)
        || !TargetRules.harmable(this, blow.attacker(), target)) {
      return;
    }
    fire(blow.attacker(), target, target.location(), false, new Strike(coating, target));
  }

  @Override
  public Outcome run(BlockUse use) {
    CraftItemEvent craft = context(CraftItemEvent.class);
    if (craft != null) {
      ItemRef coated = coated(craft.matrix(), use.level());
      if (coated == null) {
        return Outcome.MISSED;
      }
      craft.setCurrentItem(coated);
      play(use.player(), "coat", Refunds.bench(use.player()), Coating.read(coated.data().get(COATING)));
      return Outcome.QUIET;
    }
    Strike strike = context(Strike.class);
    if (strike == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    ItemRef weapon = player.inventory().mainHand();
    Coating coating = Coating.read(weapon.data().get(COATING));
    if (coating == null) {
      return Outcome.MISSED;
    }
    strike(player, strike.target(), coating, use.level());
    ItemRef spent = weapon.copy();
    write(spent, coating.hits() > 1 ? coating.withHits(coating.hits() - 1) : null);
    player.inventory().setMainHand(spent);
    return Outcome.QUIET;
  }

  private void strike(PlayerRef player, LivingRef target, Coating coating, int level) {
    boolean human = target instanceof PlayerRef;
    for (EffectInstance effect : coating.effects()) {
      int ticks = effect.durationTicks();
      if (human) {
        ticks = (int) Math.round(ticks * getConfig().playerDurationShare);
        if (WITHER.equals(effect.type())) {
          ticks = Math.min(ticks, getConfig().witherPlayerCapTicks);
        }
      }
      refresh(target, EffectInstance.of(effect.type(), Math.max(1, ticks), effect.amplifier()));
    }
    long now = System.currentTimeMillis();
    Long last = harmed.get(player.uuid());
    if (coating.harming() > 0D && (last == null || now - last >= getConfig().harmingSpacingMillis)) {
      harmed.put(player.uuid(), now);
      target.damage(coating.harming(), MAGIC, player);
    }
    play(player, "hit", target.location().add(0D, target.height() * getConfig().hitHeightShare, 0D), coating);
  }

  /** Gives {@code effect} unless the target already has it at the same or a higher level with as much time left. */
  private static void refresh(LivingRef target, EffectInstance effect) {
    EffectInstance current = target.effect(effect.type());
    if (current != null && (current.isInfinite() || current.amplifier() > effect.amplifier()
        || (current.amplifier() == effect.amplifier() && current.durationTicks() >= effect.durationTicks()))) {
      return;
    }
    target.addEffect(effect);
  }

  /** The weapon in {@code matrix} coated with the harmful potion beside it at {@code level}, or null. */
  @Nullable ItemRef coated(List<ItemRef> matrix, int level) {
    ItemRef weapon = null;
    ItemRef potion = null;
    for (ItemRef cell : matrix) {
      if (cell == null || cell.isEmpty()) {
        continue;
      }
      if (POTIONS.contains(cell.type())) {
        potion = cell;
      } else {
        weapon = cell;
      }
    }
    if (weapon == null || potion == null) {
      return null;
    }
    double share = byLevel(getConfig().durationShareByLevel, level);
    double harming = 0D;
    List<EffectInstance> carried = new ArrayList<>();
    for (EffectInstance effect : FoodMarks.effects(potion)) {
      if (Brews.INSTANT_DAMAGE.equals(effect.type())) {
        harming = byLevel(getConfig().harmingDamageByLevel, level);
      } else if (Brews.harmful(effect.type()) && !Brews.instant(effect.type())) {
        int ticks = effect.isInfinite() ? getConfig().minEffectTicks : (int) Math.round(effect.durationTicks() * share);
        carried.add(EffectInstance.of(effect.type(), Math.max(getConfig().minEffectTicks, ticks), effect.amplifier()));
      }
    }
    if (carried.isEmpty() && harming <= 0D) {
      return null;
    }
    ItemRef coated = weapon.copyWithAmount(1);
    write(coated, new Coating(byLevel(getConfig().hitsByLevel, level), harming, List.copyOf(carried)));
    return coated;
  }

  /** Writes {@code coating} and its lore line onto {@code weapon}, or clears both when null. */
  private void write(ItemRef weapon, @Nullable Coating coating) {
    if (coating == null) {
      weapon.data().remove(COATING);
      SwordBladeLore.replace(weapon, LORE, null, null);
      return;
    }
    weapon.data().set(COATING, coating.write());
    String mark = Text.key(PairMessages.signatureKey(getSlot()) + ".mark").with("hits", coating.hits()).resolve();
    SwordBladeLore.replace(weapon, LORE, null, TextFormat.GRAY + mark);
  }

  private void play(PlayerRef player, String kind, Loc at, @Nullable Coating coating) {
    Rgb potion = BrewFx.color(coating == null ? List.of() : coating.tint());
    boolean coat = "coat".equals(kind);
    FxArgs args = FxArgs.builder().text("kind", kind).color("potion", potion)
        .vector("direction", GuardFx.level(player)).build();
    cue(at, new FxCue(CraftingPairCues.LACED_STEEL, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          fx.dustBurst(potion, coat ? 8 : 6, 0.25D, 0.8F);
          fx.sound(coat ? Id.minecraft("block.brewing_stand.brew") : Id.minecraft("entity.splash_potion.break"),
              coat ? 0.5F : 0.3F, coat ? 1.4F : 1.6F);
        });
    if (coat) {
      GuardFx.packCard(this, FxAnchors.hand(player, Hand.MAIN_HAND), player, PackLook.EDGE_RING, potion, getConfig().packRingSize,
          Quat.axisAngle(1F, 0F, 0F, (float) (Math.PI / 2D)), getConfig().packRingTicks, (PlayerRef viewer) -> true);
    } else {
      GuardFx.packDrop(this, at, player, PackLook.FRAGMENT, potion, 3, 0.1D, GuardFx.level(player), DRIP_LIFT, 8);
    }
  }

  /** One landed blow and the creature it struck. */
  private record Strike(Coating coating, LivingRef target) {
  }

  /** What a weapon carries: hits left, Instant Harming damage per hit, and each lasting effect at its length. */
  private record Coating(int hits, double harming, List<EffectInstance> effects) {
    Coating withHits(int left) {
      return new Coating(left, harming, effects);
    }

    List<EffectInstance> tint() {
      return effects.isEmpty() ? List.of(EffectInstance.of(Brews.INSTANT_DAMAGE, 1, 0)) : effects;
    }

    String write() {
      StringBuilder out = new StringBuilder();
      for (EffectInstance effect : effects) {
        out.append(out.length() == 0 ? "" : ",").append(effect.type()).append('=').append(effect.amplifier()).append('=')
            .append(effect.durationTicks());
      }
      return hits + ";" + harming + ";" + out;
    }

    static @Nullable Coating read(@Nullable String text) {
      if (text == null) {
        return null;
      }
      try {
        String[] fields = text.split(";", -1);
        List<EffectInstance> effects = new ArrayList<>();
        if (!fields[2].isEmpty()) {
          for (String entry : fields[2].split(",")) {
            String[] part = entry.split("=");
            effects.add(EffectInstance.of(Id.parse(part[0]), Integer.parseInt(part[2]), Integer.parseInt(part[1])));
          }
        }
        Coating coating = new Coating(Integer.parseInt(fields[0]), Double.parseDouble(fields[1]), List.copyOf(effects));
        return coating.hits() > 0 ? coating : null;
      } catch (RuntimeException malformed) {
        return null;
      }
    }
  }

  @ConfigDescription("A melee weapon crafted with a harmful potion carries its effects into every hit for a number of hits.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Landed hits a coating lasts at levels 1, 2 and 3.", impact = "Higher values keep the coating longer.")
    int[] hitsByLevel = {32, 48, 64};
    @ConfigDoc(value = "Share of the potion's length each hit gives at levels 1, 2 and 3.", impact = "Higher values make each hit's effect last longer.")
    double[] durationShareByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "Magic damage per hit from a coating of Instant Harming at levels 1, 2 and 3.", impact = "Higher values make Harming coatings hit harder.")
    double[] harmingDamageByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Share of the length a player takes compared with a creature.", impact = "Lower values shorten effects on players.")
    double playerDurationShare = 0.5D;
    @ConfigDoc(value = "Longest Wither a hit gives a player, in ticks.", impact = "Higher values let Wither coatings hold players longer.")
    int witherPlayerCapTicks = 60;
    @ConfigDoc(value = "Milliseconds between two Instant Harming damages from one player.", impact = "Higher values slow Harming coatings against fast swings.")
    long harmingSpacingMillis = 500L;
    @ConfigDoc(value = "Shortest length an effect carries, in ticks.", impact = "Higher values keep brief effects from vanishing at low shares.")
    int minEffectTicks = 20;
    @ConfigDoc(value = "Height of the hit puff on the target, as a share of its height.", impact = "Higher values draw the puff nearer the head.")
    double hitHeightShare = 0.6D;
    @ConfigDoc(value = "Size of the pack ring drawn when a weapon is coated, in blocks.", impact = "Higher values draw a wider ring.")
    double packRingSize = 0.9D;
    @ConfigDoc(value = "Ticks the pack ring stays.", impact = "Higher values keep the ring longer.")
    int packRingTicks = 8;
  }
}
