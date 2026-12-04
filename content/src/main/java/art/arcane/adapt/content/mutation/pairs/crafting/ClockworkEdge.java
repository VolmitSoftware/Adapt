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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.chronos.ChronosAberrantTouch;
import art.arcane.adapt.content.adaptation.chronos.ChronosRoot;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.CraftingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Crafting leading Chronos, second ability: a sword or axe crafted with a clock carries Aberrant Touch, its hits
 * stacking slowness that roots the target at the threshold.
 */
public final class ClockworkEdge extends PairAbility<ClockworkEdge.Config> {
  static final Id RECIPE = Id.adapt("crafting-clockwork-edge");
  private static final DataKey<Byte> CLOCKWORK = DataKey.adapt("clockwork_edge", DataCodecs.BYTE);
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final Map<UUID, int[]> hits = new ConcurrentHashMap<>();

  public ClockworkEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("comparator"));
    requires(ChronosAberrantTouch.ID);
    Set<Id> weapons = new LinkedHashSet<>();
    for (String material : List.of("wooden", "stone", "copper", "iron", "golden", "diamond", "netherite")) {
      for (Id weapon : List.of(Id.minecraft(material + "_sword"), Id.minecraft(material + "_axe"))) {
        if (AdaptApi.platform().host().items().isItem(weapon)) {
          weapons.add(weapon);
        }
      }
    }
    registerRecipe(RecipeSpec.shapeless(RECIPE, List.of(new Ingredient.AnyOf(weapons), Ingredient.of(Id.minecraft("clock"))),
        AdaptApi.platform().host().items().create(Id.minecraft("iron_sword"), 1)));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().hitsPerStackByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().levelsBelowByLevel, level)), 2);
  }

  @Override
  public void unregister() {
    hits.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(PrepareItemCraftEvent e) {
    if (RECIPE.equals(e.recipeKey())) {
      ItemRef wound = getActiveLevel(e.player()) > 0 ? wound(e.matrix()) : null;
      e.setResult(wound == null ? AdaptApi.platform().host().items().empty() : wound);
    }
  }

  @Nullable ItemRef wound(List<ItemRef> matrix) {
    for (ItemRef cell : matrix) {
      if (cell != null && !cell.isEmpty() && (cell.type().path().endsWith("_sword") || cell.type().path().endsWith("_axe"))
          && cell.data().get(CLOCKWORK) == null) {
        ItemRef wound = cell.copyWithAmount(1);
        wound.data().set(CLOCKWORK, (byte) 1);
        List<String> lore = new ArrayList<>(wound.lore());
        lore.add(TextFormat.AQUA + Text.key(getLocalizationKey() + ".name").resolve());
        wound.setLore(lore);
        ItemVariants.apply(wound, ItemVariants.CLOCKWORK_EDGE);
        return wound;
      }
    }
    return null;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef player && e.entity() instanceof LivingRef target && !(target instanceof PlayerRef)
        && player.inventory().mainHand().data().get(CLOCKWORK) != null && getActiveLevel(player) > 0) {
      fire(player, null, target.location(), false, target);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityRemoveEvent e) {
    hits.remove(e.entity().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = context(LivingRef.class);
    int touch = Parents.level(use.player(), ChronosAberrantTouch.ID);
    if (target == null || touch <= 0) {
      return Outcome.MISSED;
    }
    int[] count = hits.computeIfAbsent(target.uuid(), (UUID id) -> new int[2]);
    count[0]++;
    if (count[0] < byLevel(getConfig().hitsPerStackByLevel, use.level())) {
      return Outcome.MISSED;
    }
    count[0] = 0;
    count[1]++;
    int cap = Math.max(0, touch - byLevel(getConfig().levelsBelowByLevel, use.level()));
    if (count[1] >= getConfig().rootAtStacks) {
      hits.remove(target.uuid());
      ChronosRoot.root(target, getConfig().rootTicks, getConfig().rootAmplifier);
      return Outcome.INSTANT;
    }
    EffectInstance slow = target.effect(SLOWNESS);
    int amplifier = Math.min(cap, slow == null ? 0 : slow.amplifier() + 1);
    target.addEffect(EffectInstance.of(SLOWNESS, getConfig().slownessTicks, amplifier));
    cue(target.location().add(0, target.height() + 0.4D, 0), new FxCue(CraftingDeclarations.CUE_CLOCK_RING,
            FxArgs.builder().integer("stacks", count[1]).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter unused) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("A sword or axe crafted with a clock carries Aberrant Touch: its hits stack slowness that roots at the threshold.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hits for one slowness stack at levels 1, 2 and 3.", impact = "Lower values stack faster.")
    int[] hitsPerStackByLevel = {2, 1, 1};
    @ConfigDoc(value = "Levels below your Aberrant Touch the stacks cap at, at levels 1, 2 and 3.", impact = "Lower values let stacks slow harder.")
    int[] levelsBelowByLevel = {2, 1, 0};
    @ConfigDoc(value = "Stacks that root the target.", impact = "Lower values root sooner.")
    int rootAtStacks = 4;
    @ConfigDoc(value = "Ticks each slowness stack lasts.", impact = "Higher values keep targets slow longer.")
    int slownessTicks = 60;
    @ConfigDoc(value = "Ticks a root holds.", impact = "Higher values hold rooted targets longer.")
    int rootTicks = 30;
    @ConfigDoc(value = "Slowness amplifier of the root.", impact = "Higher values hold tighter.")
    int rootAmplifier = 6;
  }
}
