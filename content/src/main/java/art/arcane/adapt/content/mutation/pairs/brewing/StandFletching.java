package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.adaptation.brewing.BrewingLingering;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Brewing leading Ranged, first ability: the stand tips your arrows. A vanilla stand takes no arrows in its bottle
 * slots, so sneak-right-click your own stand with arrows in hand: one finished potion in it tips a bundle of them, at
 * Lingering Brew's longer lengths when you have learned it.
 */
public final class StandFletching extends PairAbility<StandFletching.Config> {
  private static final Id ARROW = Id.minecraft("arrow");
  private static final Id TIPPED_ARROW = Id.minecraft("tipped_arrow");
  private static final Id BREWING_STAND = Id.minecraft("brewing_stand");
  private static final double ARROW_SHARE = 0.125D;
  private static final double REACH = 5.0D;
  private Subscription fletchKey = Subscription.NONE;

  public StandFletching(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tipped_arrow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().arrowsByLevel, level)), 1);
    statLore(v, Format.pc(byLevel(getConfig().lingeringShareByLevel, level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    fletchKey.cancel();
    fletchKey = BindingRoute.on(this, BrewingDeclarations.BIND_STAND_FLETCHING, this::pressed);
  }

  @Override
  public void unregister() {
    fletchKey.cancel();
    fletchKey = Subscription.NONE;
    super.unregister();
  }

  private void pressed(PlayerRef player) {
    BlockRef block = player.targetBlock(REACH);
    if (block == null || !BREWING_STAND.equals(block.type()) || !ARROW.equals(player.inventory().mainHand().type())
        || getActiveLevel(player) <= 0 || !player.uuid().equals(BlockOwners.owner(block).orElse(null))) {
      return;
    }
    fire(player, null, block.center(), false, block);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.clickedBlock();
    if (!BindingRoute.vanilla(player, BrewingDeclarations.BIND_STAND_FLETCHING) || e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || block == null
        || !BREWING_STAND.equals(block.type()) || !player.isSneaking() || e.item() == null
        || !ARROW.equals(e.item().type()) || getActiveLevel(player) <= 0
        || !player.uuid().equals(BlockOwners.owner(block).orElse(null))) {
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
    ItemRef arrows = player.inventory().mainHand();
    if (stand.isEmpty() || !ARROW.equals(arrows.type())) {
      return Outcome.MISSED;
    }
    int slot = potionSlot(stand.get());
    if (slot < 0) {
      return Outcome.MISSED;
    }
    double share = ARROW_SHARE * lingering(player, use.level());
    List<EffectInstance> tipped = new ArrayList<>();
    for (EffectInstance effect : Brews.effects(stand.get().bottle(slot))) {
      tipped.add(Brews.stretched(effect, share));
    }
    int count = Math.min(arrows.amount(), byLevel(getConfig().arrowsByLevel, use.level()));
    ItemRef tips = AdaptApi.platform().host().items().create(TIPPED_ARROW, count);
    tips.setPotionContents(PotionContents.EMPTY.withCustomEffects(tipped));
    arrows.setAmount(arrows.amount() - count);
    player.inventory().setMainHand(arrows.amount() <= 0 ? AdaptApi.platform().host().items().empty() : arrows);
    Brews.fly(tips, use.center(), player);
    for (ItemRef leftover : player.inventory().addItem(tips)) {
      player.world().dropItemNaturally(player.location().position(), leftover);
    }
    stand.get().setBottle(slot, AdaptApi.platform().host().items().create(Id.minecraft("glass_bottle"), 1));
    cue(use.center(), FxCue.of(BrewingDeclarations.Cues.ARROW_DIP), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
        .particle(Particles.WITCH, 10, 0.3D, 0.3D, 0.3D, 0D, 0D));
    return Outcome.INSTANT;
  }

  private static int potionSlot(BrewingStandRef stand) {
    for (int slot = 0; slot < BrewingStandRef.BOTTLE_SLOTS; slot++) {
      if (!Brews.effects(stand.bottle(slot)).isEmpty()) {
        return slot;
      }
    }
    return -1;
  }

  private double lingering(PlayerRef player, int level) {
    BrewingLingering lingering = PairAbility.owned(BrewingLingering.ID, BrewingLingering.class);
    int learned = lingering == null || !lingering.isEnabled() ? 0 : Brews.parentLevel(lingering, player);
    if (learned <= 0) {
      return 1D;
    }
    double boost = lingering.getPercentBoost(lingering.getLevelPercent(learned));
    return 1D + ((boost - 1D) * byLevel(getConfig().lingeringShareByLevel, level));
  }

  @ConfigDescription("Sneak-right-click your stand with arrows to tip them with a finished potion in it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Arrows one potion tips at levels 1, 2 and 3.", impact = "Higher values tip more arrows per potion.")
    int[] arrowsByLevel = {8, 12, 16};
    @ConfigDoc(value = "Share of Lingering Brew's longer length the arrows get, at levels 1, 2 and 3.", impact = "Higher values make tipped arrows last longer.")
    double[] lingeringShareByLevel = {0.5D, 0.75D, 1D};
  }
}
