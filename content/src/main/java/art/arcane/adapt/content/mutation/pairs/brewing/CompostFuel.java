package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;

import java.util.Optional;

/**
 * Brewing leading Herbalism, third ability: bone meal fuels your stands in place of blaze powder. The fuel slot only
 * takes blaze powder, so right-click your own stand with bone meal to feed it a few brews' worth.
 */
public final class CompostFuel extends PairAbility<CompostFuel.Config> {
  private static final Id BONE_MEAL = Id.minecraft("bone_meal");
  private static final Id BREWING_STAND = Id.minecraft("brewing_stand");

  public CompostFuel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_meal"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().brewsByLevel, level)), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.clickedBlock();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || block == null
        || !BREWING_STAND.equals(block.type()) || e.item() == null || !BONE_MEAL.equals(e.item().type())
        || getActiveLevel(player) <= 0 || !player.uuid().equals(BlockOwners.owner(block).orElse(null))) {
      return;
    }
    if (fire(player, null, block.center(), false, block)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef block = context(BlockRef.class);
    Optional<BrewingStandRef> stand = block == null ? Optional.empty() : block.brewingStand();
    PlayerRef player = use.player();
    ItemRef meal = player.inventory().mainHand();
    if (stand.isEmpty() || !BONE_MEAL.equals(meal.type()) || stand.get().fuelLevel() >= getConfig().fullFuel) {
      return Outcome.MISSED;
    }
    stand.get().setFuelLevel(Math.min(getConfig().fullFuel, stand.get().fuelLevel() + byLevel(getConfig().brewsByLevel, use.level())));
    Brews.fly(meal, player.location().add(0D, 1D, 0D), use.center());
    meal.setAmount(meal.amount() - 1);
    player.inventory().setMainHand(meal);
    cue(use.center(), FxCue.of(BrewingDeclarations.Cues.FUEL_FILL), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
        .particle(Particles.COMPOSTER, 8, 0.3D, 0.3D, 0.3D, 0D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Right-click your stand with bone meal to fuel it in place of blaze powder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Brews of fuel one bone meal gives at levels 1, 2 and 3.", impact = "Higher values stretch each bone meal further.")
    int[] brewsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Most fuel a stand holds, in brews, as a full blaze powder load.", impact = "Higher values let stands store more fuel.")
    int fullFuel = 20;
  }
}
