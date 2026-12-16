package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftReceipt;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.crafting.RareIngredients;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Crafting leading Chronos, third ability: repeating the last recipe soon after hands some ingredients back. */
public final class FamiliarPattern extends PairAbility<FamiliarPattern.Config> {
  private final Map<UUID, Last> last = playerState();

  public FamiliarPattern(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("repeater"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().refundByLevel, level)), 1);
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    if (!Refunds.takes(e) || getActiveLevel(player) <= 0) {
      return;
    }
    SkillCrafting.afterCraft(e, receipt -> fire(player, null, player.location(), false, receipt));
  }

  @Override
  public Outcome run(BlockUse use) {
    CraftReceipt receipt = context(CraftReceipt.class);
    if (receipt == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Id recipe = receipt.click().recipeKey() != null ? receipt.click().recipeKey() : receipt.result();
    long now = System.currentTimeMillis();
    Last previous = last.put(player.uuid(), new Last(recipe, now));
    if (previous == null || !previous.recipe().equals(recipe)
        || now - previous.at() > byLevel(getConfig().windowMillisByLevel, use.level())) {
      return Outcome.MISSED;
    }
    if (receipt.ingredients().size() < getConfig().minimumMaterials) {
      return Outcome.MISSED;
    }
    List<Id> refundable = new ArrayList<>();
    for (Id material : receipt.ingredients()) {
      if (receipt.available(material) && !Refunds.reversible(receipt.result(), material)) {
        refundable.add(material);
      }
    }
    if (refundable.isEmpty()) {
      return Outcome.MISSED;
    }
    int refunds = byLevel(getConfig().refundByLevel, use.level());
    boolean gave = false;
    for (int refund = 0; refund < refunds && !refundable.isEmpty(); refund++) {
      Id material = RareIngredients.pick(refundable, getConfig().rareIngredients, getConfig().rareRefundChance,
          ThreadLocalRandom.current());
      if (material == null || !receipt.claim(material)) {
        break;
      }
      Refunds.give(player, material, 1);
      gave = true;
      if (!receipt.available(material)) {
        refundable.remove(material);
      }
    }
    if (!gave) {
      return Outcome.MISSED;
    }
    Loc chest = player.location().add(0, 1, 0);
    cue(chest, new FxCue(CraftingPairCues.FAMILIAR_REWIND, FxArgs.builder().vector("bench", Refunds.bench(player).position()
            .subtract(chest.position())).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.REVERSE_PORTAL, 6, 0, 0.2D, 0, 0.25D, 0.05D)
            .sound(Sounds.BLOCK_NOTE_BLOCK_CHIME, 0.4F, 1.6F));
    return Outcome.INSTANT;
  }

  private record Last(Id recipe, long at) {
  }

  @ConfigDescription("Crafting the same recipe again soon after hands back ingredients, and each repeat refreshes the window.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ingredients handed back per repeat at levels 1, 2 and 3.", impact = "Higher values refund more per repeat.")
    int[] refundByLevel = {1, 1, 2};
    @ConfigDoc(value = "How long a craft is remembered at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time between repeats.")
    long[] windowMillisByLevel = {10_000L, 20_000L, 30_000L};
    @ConfigDoc(value = "Different materials a recipe needs before repeats refund, as Thrifty Hands asks.", impact = "Lower values let simple recipes refund too; below 3 can loop with storage blocks.")
    int minimumMaterials = 3;
    @ConfigDoc(value = RareIngredients.DOC, impact = RareIngredients.IMPACT)
    List<String> rareIngredients = new ArrayList<>(RareIngredients.DEFAULTS);
    @ConfigDoc(value = "Chance a refund that lands on a rare ingredient hands it back; otherwise a common ingredient comes back instead.", impact = "Higher values return nether stars and other rare parts more often.")
    double rareRefundChance = 0.02;
  }
}
