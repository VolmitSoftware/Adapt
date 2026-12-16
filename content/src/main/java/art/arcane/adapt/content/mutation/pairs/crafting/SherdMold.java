package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingRefusals;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Crafting leading Discovery, second ability: a pottery sherd pressed into clay at the table makes a copy of it, the
 * original coming back, a few copies a day.
 */
public final class SherdMold extends PairAbility<SherdMold.Config> {
  static final Id RECIPE = Id.adapt("crafting-sherd-mold");
  private static final Id CLAY = Id.minecraft("clay_ball");
  /** Copies pressed today, kept through a quit so a relog does not reset the day's count. */
  private final Map<UUID, Day> pressed = new ConcurrentHashMap<>();

  public SherdMold(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brick"));
    registerRecipe(RecipeSpec.shapeless(RECIPE, List.of(new Ingredient.Tag(Id.minecraft("decorated_pot_sherds")),
        Ingredient.of(CLAY)), AdaptApi.platform().host().items().create(Id.minecraft("brick"), 1)),
        () -> Text.key("adapt.mutated.signature.crafting.discovery.second.condition"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().clayByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().copiesPerDayByLevel, level)), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void unregister() {
    pressed.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    LocalDate today = LocalDate.now();
    pressed.values().removeIf((Day day) -> !day.date().equals(today));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    if (RECIPE.equals(e.recipeKey())) {
      ItemRef sherd = sherd(e.matrix());
      e.setResult(sherd == null || getActiveLevel(e.player()) <= 0 ? AdaptApi.platform().host().items().empty() : sherd.copyWithAmount(1));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (!RECIPE.equals(e.recipeKey()) || sherd(e.matrix()) == null || level <= 0) {
      return;
    }
    Text missing = !Refunds.takes(e) || Refunds.batch(e) ? Text.key(CraftingRefusals.ONE_AT_A_TIME) : missing(player, level);
    if (missing != null) {
      e.setCancelled(true);
      CraftingRefusals.refuse(this, player, missing);
    } else if (!fire(player, null, player.location(), false, e)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    CraftItemEvent e = context(CraftItemEvent.class);
    ItemRef sherd = e == null ? null : sherd(e.matrix());
    PlayerRef player = use.player();
    if (sherd == null) {
      return Outcome.MISSED;
    }
    if (missing(player, use.level()) != null) {
      return Outcome.MISSED;
    }
    int extraClay = byLevel(getConfig().clayByLevel, use.level()) - 1;
    List<ItemRef> clay = Refunds.take(player, List.of(CLAY), extraClay);
    if (clay == null) {
      return Outcome.MISSED;
    }
    LocalDate today = LocalDate.now();
    pressed.put(player.uuid(), new Day(today, madeToday(player) + 1));
    ItemRef original = sherd.copyWithAmount(1);
    e.setCurrentItem(original.copy());
    SkillCrafting.onCraftFailure(e, () -> {
      pressed.computeIfPresent(player.uuid(), (id, day) ->
          day.date().equals(today) ? new Day(today, day.copies() - 1) : day);
      clay.forEach(item -> Refunds.give(player, item));
    });
    SkillCrafting.afterCraft(e, receipt -> Refunds.give(player, original));
    return Outcome.INSTANT;
  }

  /** What a copy at {@code level} lacks: a copy left today, or the extra clay in the inventory; null when it can be made. */
  private @Nullable Text missing(PlayerRef player, int level) {
    if (madeToday(player) >= byLevel(getConfig().copiesPerDayByLevel, level)) {
      return Text.key("adapt.mutated.signature.crafting.discovery.second.none_left");
    }
    int extraClay = byLevel(getConfig().clayByLevel, level) - 1;
    if (extraClay > 0 && !player.inventory().contains(CLAY, extraClay)) {
      return Text.key("adapt.mutated.signature.crafting.discovery.second.clay").withMarkup("count", String.valueOf(extraClay));
    }
    return null;
  }

  private int madeToday(PlayerRef player) {
    Day day = pressed.get(player.uuid());
    return day != null && day.date().equals(LocalDate.now()) ? day.copies() : 0;
  }

  private static @Nullable ItemRef sherd(List<ItemRef> matrix) {
    for (ItemRef cell : matrix) {
      if (cell != null && !cell.isEmpty() && cell.type().path().endsWith("_pottery_sherd")) {
        return cell;
      }
    }
    return null;
  }

  private record Day(LocalDate date, int copies) {
  }

  @ConfigDescription("A pottery sherd pressed into clay at the table makes a copy of it, a few times a day.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Clay balls one copy costs at levels 1, 2 and 3, counting the one in the grid.", impact = "Lower values make copies cheaper.")
    int[] clayByLevel = {4, 3, 2};
    @ConfigDoc(value = "Copies a day at levels 1, 2 and 3.", impact = "Higher values allow more copies.")
    int[] copiesPerDayByLevel = {1, 2, 3};
  }
}
