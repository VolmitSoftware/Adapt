package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingProvisioner;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Crafting, first ability: a Harvest Moon sweep with a crafting table in your off hand bakes part of
 * the harvest on the spot: wheat into bread, potatoes into baked potatoes and beetroots into soup, a bowl each. From
 * level 2, Provisioner adds a portion to each batch.
 */
public final class FieldBaker extends PairAbility<FieldBaker.Config> implements HarvestMoon.SweepHook {
  private static final Id TABLE = Id.minecraft("crafting_table");
  private static final Id WHEAT = Id.minecraft("wheat");
  private static final Id POTATO = Id.minecraft("potato");
  private static final Id BEETROOT = Id.minecraft("beetroot");
  private static final Id BOWL = Id.minecraft("bowl");
  private static final List<Recipe> RECIPES = List.of(
      new Recipe(WHEAT, 3, Id.minecraft("bread"), null),
      new Recipe(POTATO, 1, Id.minecraft("baked_potato"), null),
      new Recipe(BEETROOT, 6, Id.minecraft("beetroot_soup"), BOWL));
  private static final long OVEN_TICKS = 10L;
  private final Map<UUID, Sweep> sweeps = new ConcurrentHashMap<>();

  public FieldBaker(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bread"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean takesProduce(PlayerRef p) {
    ItemRef off = p.inventory().offHand();
    return off != null && TABLE.equals(off.type()) && getActiveLevel(p) > 0 && usable();
  }

  @Override
  public List<ItemRef> swept(PlayerRef p, BlockRef target, boolean farmed, List<ItemRef> produce) {
    if (produce.isEmpty() || !takesProduce(p)) {
      return produce;
    }
    Sweep sweep = new Sweep(produce, new ArrayList<>(produce));
    sweeps.put(p.uuid(), sweep);
    try {
      fire(p, null, target.center(), farmed);
    } finally {
      sweeps.remove(p.uuid());
    }
    return sweep.left();
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Sweep sweep = sweeps.get(player.uuid());
    if (sweep == null) {
      return Outcome.MISSED;
    }
    Map<Id, Integer> produce = new HashMap<>();
    List<ItemRef> rest = new ArrayList<>();
    sort(sweep.produce(), produce, rest);
    double share = byLevel(getConfig().shareByLevel, use.level());
    int extra = use.level() >= getConfig().provisionerLevel
        && HerbalismParts.level(CraftingProvisioner.ID, player) > 0 ? getConfig().extraPortions : 0;
    int baked = 0;
    for (Recipe recipe : RECIPES) {
      int have = produce.getOrDefault(recipe.input(), 0);
      int batches = (int) Math.floor(have * share) / recipe.inputs();
      if (recipe.container() != null && batches > 0) {
        batches = player.inventory().removeItem(recipe.container(), batches);
      }
      int left = have - (batches * recipe.inputs());
      if (batches > 0) {
        rest.add(items(recipe.output(), batches + extra));
        baked += batches;
        bakeInFlight(player, use.center(), recipe, batches);
      }
      if (left > 0) {
        rest.add(items(recipe.input(), left));
      }
    }
    if (baked <= 0) {
      return Outcome.MISSED;
    }
    sweep.left().clear();
    sweep.left().addAll(rest);
    if (!ExcavationFidelity.flies()) {
      fx(use.center(), FxPriority.TRANSITION, FxKind.AESTHETIC, player).burst(Particles.SMOKE, 6, 0.3D);
    }
    return Outcome.INSTANT;
  }

  /** Raw produce flies up from the field, puffs through an oven halfway and lands with the player as the baked food. */
  private void bakeInFlight(PlayerRef player, Loc field, Recipe recipe, int batches) {
    if (!ExcavationFidelity.flies()) {
      return;
    }
    Loc to = player.location();
    Loc oven = new Loc(field.world(), (field.x() + to.x()) / 2D, Math.max(field.y(), to.y()) + 2D,
        (field.z() + to.z()) / 2D, 0F, 0F);
    ExcavationFidelity.flyTo(items(recipe.input(), Math.min(8, batches * recipe.inputs())), field, oven, null);
    Runnable landing = () -> {
      HerbalismFidelity.cue(this, oven, "oven_puff", FxArgs.EMPTY, FxPriority.TRANSITION, FxKind.AESTHETIC, player,
          (FxEmitter ignored) -> {
          });
      ExcavationFidelity.flyIn(items(recipe.output(), Math.min(8, batches)), oven, player, null);
    };
    if (!AdaptApi.scheduler().runAt(oven, landing, OVEN_TICKS)) {
      landing.run();
    }
  }

  private static void sort(List<ItemRef> items, Map<Id, Integer> produce, List<ItemRef> rest) {
    for (ItemRef item : items) {
      if (RECIPES.stream().anyMatch((Recipe recipe) -> recipe.input().equals(item.type()))) {
        produce.merge(item.type(), item.amount(), Integer::sum);
      } else {
        rest.add(item);
      }
    }
  }

  private static ItemRef items(Id type, int amount) {
    return AdaptApi.platform().host().items().create(type, amount);
  }

  private record Recipe(Id input, int inputs, Id output, Id container) {
  }

  private record Sweep(List<ItemRef> produce, List<ItemRef> left) {
  }

  @ConfigDescription("Harvest Moon with a crafting table in your off hand bakes the harvest into food.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the harvest baked at levels 1, 2 and 3.", impact = "Higher values bake more of each harvest.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Level from which Provisioner adds portions.", impact = "Lower values give the extra portions sooner.")
    int provisionerLevel = 2;
    @ConfigDoc(value = "Portions Provisioner adds to each batch.", impact = "Higher values bake more food per harvest.")
    int extraPortions = 1;
  }
}
