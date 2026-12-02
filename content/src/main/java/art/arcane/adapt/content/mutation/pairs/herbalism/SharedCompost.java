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

/**
 * Herbalism leading Golemancy, second ability: a Compost Cascade beside your Deposit Node composts the seeds and produce
 * your golems delivered there and puts bone meal back in the node for each Harvester nearby.
 */
public final class SharedCompost extends PairAbility<SharedCompost.Config> {
  private Subscription cascadeHook = Subscription.NONE;

  private static final Id BONE_MEAL = Id.minecraft("bone_meal");

  public SharedCompost(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("composter"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().boneMealPerHarvesterByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    cascadeHook = HerbalismCompostCascade.PRESSES.before(this, (PlayerRef player) -> {
      BlockRef composter = HerbalismG5Parts.pressTarget(player);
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
    BlockRef composter = HerbalismG5Parts.cascadeTarget(e);
    if (composter != null && getActiveLevel(e.player()) > 0) {
      fire(e.player(), null, composter.center(), false, composter);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef composter = context(BlockRef.class);
    PlayerRef player = use.player();
    HerbalismCompostCascade cascade = PairAbility.owned(HerbalismCompostCascade.ID, HerbalismCompostCascade.class);
    InventoryRef deposit = composter == null ? null
        : HerbalismG5Parts.deposit(this, player, composter.center(), getConfig().nodeReach);
    if (deposit == null || cascade == null) {
      return Outcome.MISSED;
    }
    int left = getConfig().maxItems;
    int taken = 0;
    for (int slot = 0; slot < deposit.size() && left > 0; slot++) {
      ItemRef stack = deposit.item(slot);
      if (stack == null || stack.isEmpty() || !cascade.isCompostable(stack.type())) {
        continue;
      }
      int take = Math.min(left, stack.amount());
      ItemRef rest = stack.copy();
      rest.setAmount(stack.amount() - take);
      deposit.setItem(slot, rest.amount() > 0 ? rest : AdaptApi.platform().host().items().empty());
      left -= take;
      taken += take;
    }
    if (taken <= 0) {
      return Outcome.MISSED;
    }
    HerbalismG5Parts.fill(composter, taken / Math.max(1, getConfig().itemsPerLevel));
    int harvesters = HerbalismG5Parts.harvesters(player, composter.center(), getConfig().harvesterRadius,
        getConfig().maxHarvesters).size();
    int boneMeal = Math.min(taken / Math.max(1, getConfig().itemsPerBoneMeal),
        harvesters * byLevel(getConfig().boneMealPerHarvesterByLevel, use.level()));
    if (boneMeal > 0) {
      for (ItemRef rest : deposit.addItem(AdaptApi.platform().host().items().create(BONE_MEAL, boneMeal))) {
        composter.world().dropItem(composter.center().add(0D, 0.7D, 0D).position(), rest);
      }
    }
    cue(composter.center(), new FxCue(Id.adapt("herbalism/compost_fill"), FxArgs.builder().id("accent", Id.adapt("sprout")).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
            .particle(Particles.COMPOSTER, 12, 0, 0.5D, 0, 0.5D, 0.02D)
            .sound(Sounds.BLOCK_COMPOSTER_FILL, 0.6F, 1.1F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Compost Cascade beside your Deposit Node composts what your golems delivered and returns bone meal for them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bone meal put in the node for each Harvester golem nearby at levels 1, 2 and 3.", impact = "Higher values feed your golem farms more.")
    int[] boneMealPerHarvesterByLevel = {1, 2, 3};
    @ConfigDoc(value = "How far from the composter the Deposit Node may be, in blocks.", impact = "Higher values let nodes further away count as beside it.")
    double nodeReach = 2D;
    @ConfigDoc(value = "How far from the composter Harvester golems count, in blocks.", impact = "Higher values count golems working further off.")
    double harvesterRadius = 32D;
    @ConfigDoc(value = "Most Harvester golems counted per cascade.", impact = "Lower values cap the bone meal per cascade.")
    int maxHarvesters = 8;
    @ConfigDoc(value = "Most items taken from the node per cascade.", impact = "Higher values empty the node faster.")
    int maxItems = 64;
    @ConfigDoc(value = "Items composted for each composter level.", impact = "Lower values fill the composter faster.")
    int itemsPerLevel = 2;
    @ConfigDoc(value = "Items composted for each bone meal paid out, at most.", impact = "Lower values let less compost pay more bone meal.")
    int itemsPerBoneMeal = 4;
  }
}
