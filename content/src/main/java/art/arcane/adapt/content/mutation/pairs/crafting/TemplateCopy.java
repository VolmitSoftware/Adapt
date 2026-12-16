package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.crafting.CraftingRefusals;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Crafting leading Architect, second ability: a Mason's Template and paper craft into copies of its shape. */
public final class TemplateCopy extends PairAbility<TemplateCopy.Config> {
  static final Id RECIPE = MasonsTemplate.COPY_RECIPE;
  private static final Id PAPER = Id.minecraft("paper");

  public TemplateCopy(MutationSlot slot) {
    super(slot, Config.class, PAPER);
    ItemRef paper = AdaptApi.platform().host().items().create(PAPER, 1);
    Ingredient template = new Ingredient.Matching(PAPER, paper, (ItemRef item) -> shape(item) != null);
    registerRecipe(RecipeSpec.shapeless(RECIPE, List.of(template, new Ingredient.Matching(PAPER, paper, TemplateCopy::blank)), paper));
  }

  /**
   * Plain paper, matched rather than listed by type: Paper's shapeless matching sets aside every stack of an item type
   * once one stack of it fills a matched slot, so a listed plain paper beside the matched template never matched.
   */
  static boolean blank(ItemRef item) {
    MasonsTemplate tool = MasonsTemplate.find();
    return tool == null || tool.read(item).isEmpty();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().copiesByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().paperPerCopyByLevel, level)), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    if (!RECIPE.equals(e.recipeKey())) {
      return;
    }
    MasonsTemplate.Data source = only(e.matrix());
    MasonsTemplate tool = MasonsTemplate.find();
    e.setResult(source == null || tool == null || getActiveLevel(e.player()) <= 0
        ? AdaptApi.platform().host().items().empty() : tool.create(copy(source)));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(CraftItemEvent e) {
    if (!RECIPE.equals(e.recipeKey())) {
      return;
    }
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (only(e.matrix()) == null || level <= 0) {
      return;
    }
    if (!Refunds.takes(e) || Refunds.batch(e)) {
      e.setCancelled(true);
      CraftingRefusals.refuse(this, player, CraftingRefusals.ONE_AT_A_TIME);
    } else if (copies(player, level) <= 0) {
      e.setCancelled(true);
      CraftingRefusals.refuse(this, player, Text.key("adapt.mutated.signature.crafting.architect.second.paper")
          .withMarkup("count", String.valueOf(perCopy(level) - 1)));
    } else if (!fire(player, null, player.location(), false, e)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    CraftItemEvent e = context(CraftItemEvent.class);
    MasonsTemplate tool = MasonsTemplate.find();
    MasonsTemplate.Data source = e == null ? null : only(e.matrix());
    if (source == null || tool == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int perCopy = perCopy(use.level());
    int copies = copies(player, use.level());
    if (copies <= 0) {
      return Outcome.MISSED;
    }
    int extra = (copies * perCopy) - 1;
    if (extra > 0) {
      int paid = player.inventory().removeSimilar(AdaptApi.platform().host().items().create(PAPER, 1), extra);
      if (paid < extra) {
        Refunds.give(player, PAPER, paid);
        return Outcome.MISSED;
      }
      SkillCrafting.onCraftFailure(e, () -> Refunds.give(player, PAPER, paid));
    }
    e.setCurrentItem(tool.create(copy(source)));
    SkillCrafting.afterCraft(e, receipt -> {
      for (int copy = 1; copy < copies; copy++) {
        Refunds.give(player, tool.create(copy(source)));
      }
      Refunds.give(player, tool.create(source));
    });
    return Outcome.INSTANT;
  }

  /** The shape of the single template in the grid, or null when there is not exactly one. */
  private static MasonsTemplate.@Nullable Data only(List<ItemRef> matrix) {
    MasonsTemplate.Data found = null;
    for (ItemRef cell : matrix) {
      MasonsTemplate.Data data = shape(cell);
      if (data != null) {
        if (found != null) {
          return null;
        }
        found = data;
      }
    }
    return found;
  }

  private static MasonsTemplate.@Nullable Data shape(@Nullable ItemRef item) {
    MasonsTemplate tool = MasonsTemplate.find();
    MasonsTemplate.Data data = tool == null ? null : tool.read(item).orElse(null);
    return data != null && data.hasPattern() ? data : null;
  }

  private static MasonsTemplate.Data copy(MasonsTemplate.Data source) {
    MasonsTemplate.Data copy = new MasonsTemplate.Data();
    copy.pattern = source.pattern;
    copy.turns = source.turns;
    copy.mirror = source.mirror;
    return copy;
  }

  private int perCopy(int level) {
    return Math.max(1, byLevel(getConfig().paperPerCopyByLevel, level));
  }

  /** Copies one craft makes at {@code level} from the paper in the grid and the plain paper carried. */
  private int copies(PlayerRef player, int level) {
    ItemRef paper = AdaptApi.platform().host().items().create(PAPER, 1);
    int per = perCopy(level);
    for (int copies = byLevel(getConfig().copiesByLevel, level); copies > 0; copies--) {
      int extra = copies * per - 1;
      if (extra == 0 || player.inventory().containsAtLeast(paper, extra)) {
        return copies;
      }
    }
    return 0;
  }

  @ConfigDescription("A Mason's Template crafted with paper makes copies of its shape, without any blocks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Copies one craft makes at levels 1, 2 and 3.", impact = "Higher values copy more per craft.")
    int[] copiesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Paper each copy costs at levels 1, 2 and 3, counting the one in the grid.", impact = "Higher values make copies dearer.")
    int[] paperPerCopyByLevel = {4, 2, 1};
  }
}
