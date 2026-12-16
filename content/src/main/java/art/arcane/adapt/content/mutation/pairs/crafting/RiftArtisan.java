package art.arcane.adapt.content.mutation.pairs.crafting;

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
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Crafting leading Rift, second ability: Rift Gate eyes, portkeys and eyes of ender you craft can come out as a pair. */
public final class RiftArtisan extends PairAbility<RiftArtisan.Config> {
  private static final Set<Id> RIFT_RECIPES = Set.of(Id.adapt("rift-recall-gate"), Id.adapt("rift-remote-access"),
      Id.minecraft("ender_eye"));
  private static final Id ENDER_EYE = Id.minecraft("ender_eye");

  public RiftArtisan(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("amethyst_cluster"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    if (rift(e.recipeKey(), e.currentItem().type()) && Refunds.takes(e) && !Refunds.batch(e) && getActiveLevel(player) > 0) {
      ItemRef result = e.currentItem().copy();
      SkillCrafting.afterCraft(e, receipt -> fire(player, null, player.location(), false, result));
    }
  }

  private static boolean rift(@Nullable Id recipe, Id result) {
    return recipe != null ? RIFT_RECIPES.contains(recipe) : ENDER_EYE.equals(result);
  }

  @Override
  public Outcome run(BlockUse use) {
    ItemRef result = context(ItemRef.class);
    if (result == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    Refunds.give(use.player(), result);
    cue(use.player().eyeLocation(), new FxCue(CraftingPairCues.RIFT_ARTISAN, FxArgs.builder()
            .vector("direction", use.player().location().direction()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Rift Gate eyes, Reliquary Portkeys and eyes of ender you craft can come out as a pair.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of the pair at levels 1, 2 and 3.", impact = "Higher values double rift crafts more often.")
    double[] chanceByLevel = {0.15D, 0.25D, 0.35D};
  }
}
