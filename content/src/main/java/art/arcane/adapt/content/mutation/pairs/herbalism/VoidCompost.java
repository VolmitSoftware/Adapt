package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismCompostCascade;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

/** Herbalism leading Rift, second ability: a Compost Cascade also draws compostable items from your ender chest. */
public final class VoidCompost extends PairAbility<VoidCompost.Config> {
  private Subscription cascadeHook = Subscription.NONE;

  private static final Id BONE_MEAL = Id.minecraft("bone_meal");

  public VoidCompost(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shulker_shell"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().itemsByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    cascadeHook = HerbalismCompostCascade.PRESSES.before(this, (PlayerRef player) -> {
      BlockRef composter = HerbalismG4Parts.pressTarget(player);
      if (composter != null && getActiveLevel(player) > 0) {
        fire(player, null, composter.center(), false, composter);
      }
    });
  }

  @Override
  public void unregister() {
    cascadeHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    BlockRef composter = HerbalismG4Parts.cascadeTarget(e);
    if (composter != null && getActiveLevel(e.player()) > 0) {
      fire(e.player(), null, composter.center(), false, composter);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef composter = context(BlockRef.class);
    PlayerRef player = use.player();
    HerbalismCompostCascade cascade = PairAbility.owned(HerbalismCompostCascade.ID, HerbalismCompostCascade.class);
    if (composter == null || cascade == null || HerbalismG4Parts.level(composter) < 0) {
      return Outcome.MISSED;
    }
    InventoryRef chest = player.enderChest();
    int left = byLevel(getConfig().itemsByLevel, use.level());
    int taken = 0;
    for (int slot = 0; slot < chest.size() && left > 0; slot++) {
      ItemRef stack = chest.item(slot);
      if (stack == null || stack.isEmpty() || !cascade.isCompostable(stack.type())) {
        continue;
      }
      int take = Math.min(left, stack.amount());
      ItemRef rest = stack.copy();
      rest.setAmount(stack.amount() - take);
      chest.setItem(slot, rest.amount() > 0 ? rest : AdaptApi.platform().host().items().empty());
      left -= take;
      taken += take;
    }
    if (taken <= 0) {
      return Outcome.MISSED;
    }
    int levels = taken / Math.max(1, getConfig().itemsPerLevel);
    int overflow = HerbalismG4Parts.fill(composter, levels);
    int boneMeal = overflow / Math.max(1, getConfig().levelsPerBoneMeal);
    if (boneMeal > 0) {
      composter.world().dropItem(composter.center().add(0D, 0.7D, 0D).position(),
          AdaptApi.platform().host().items().create(BONE_MEAL, boneMeal));
    }
    cue(composter.center(), new FxCue(Id.adapt("herbalism/compost_fill"), FxArgs.builder().id("accent", Id.adapt("pocket_rift")).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
            .particle(Particles.PORTAL, 16, 0, 0.5D, 0, 0.5D, 0.2D)
            .sound(Sounds.BLOCK_ENDER_CHEST_OPEN, 0.4F, 1.4F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Compost Cascade also draws compostable items from your ender chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most items drawn from the ender chest per cascade at levels 1, 2 and 3.", impact = "Higher values empty the chest of compost faster.")
    int[] itemsByLevel = {16, 32, 64};
    @ConfigDoc(value = "Items drawn for each composter level they fill.", impact = "Lower values fill the composter faster.")
    int itemsPerLevel = 2;
    @ConfigDoc(value = "Levels past full for each bone meal paid out.", impact = "Lower values pay more bone meal.")
    int levelsPerBoneMeal = 7;
  }
}
