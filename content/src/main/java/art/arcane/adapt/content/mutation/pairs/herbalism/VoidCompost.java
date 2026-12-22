package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.FlyInRig;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismCompostCascade;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFlights;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/** Herbalism leading Rift, second ability: a Compost Cascade also draws compostable items from your ender chest. */
public final class VoidCompost extends PairAbility<VoidCompost.Config> {
  private static final int SHOWN_ITEMS = 3;
  private static final double FOLD_HEIGHT = 0.7D;
  private static final FlyInSpec DROP = new FlyInSpec(1, 5, 0D, null);
  private static final Id BONE_MEAL = Id.minecraft("bone_meal");

  public VoidCompost(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shulker_shell"));
    requires(HerbalismCompostCascade.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().itemsByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    BlockRef composter = HerbalismG4Parts.cascadeTarget(e);
    if (composter != null && getActiveLevel(e.player()) > 0) {
      fire(e.player(), null, composter.center(), false, composter);
    }
  }

  private static boolean eligible(ItemRef stack, HerbalismCompostCascade cascade) {
    return stack != null && !stack.isEmpty() && cascade.isCompostable(stack.type())
        && stack.isSimilar(AdaptApi.platform().host().items().create(stack.type(), 1));
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef composter = context(BlockRef.class);
    PlayerRef player = use.player();
    HerbalismCompostCascade cascade = PairAbility.owned(HerbalismCompostCascade.ID, HerbalismCompostCascade.class);
    if (composter == null || cascade == null || HerbalismG4Parts.level(composter) < 0
        || !canInteract(player, composter.location())) {
      return Outcome.MISSED;
    }
    InventoryRef chest = player.enderChest();
    int budget = byLevel(getConfig().itemsByLevel, use.level());
    int available = 0;
    for (int slot = 0; slot < chest.size() && available < budget; slot++) {
      ItemRef stack = chest.item(slot);
      if (eligible(stack, cascade)) {
        available += stack.amount();
      }
    }
    int perLevel = Math.max(1, getConfig().itemsPerLevel);
    int perMeal = Math.max(1, getConfig().levelsPerBoneMeal);
    int fill = HerbalismG4Parts.FULL_COMPOSTER - HerbalismG4Parts.level(composter);
    int levels = Math.min(budget, available) / perLevel;
    int spare = Math.max(0, levels - fill) % perMeal;
    int left = (levels - spare) * perLevel;
    int taken = 0;
    List<Id> kinds = new ArrayList<>();
    for (int slot = 0; slot < chest.size() && left > 0; slot++) {
      ItemRef stack = chest.item(slot);
      if (!eligible(stack, cascade)) {
        continue;
      }
      int take = Math.min(left, stack.amount());
      ItemRef rest = stack.copy();
      rest.setAmount(stack.amount() - take);
      chest.setItem(slot, rest.amount() > 0 ? rest : AdaptApi.platform().host().items().empty());
      left -= take;
      taken += take;
      if (kinds.size() < SHOWN_ITEMS && !kinds.contains(stack.type())) {
        kinds.add(stack.type());
      }
    }
    if (taken <= 0) {
      return Outcome.MISSED;
    }
    int overflow = HerbalismG4Parts.fill(composter, taken / perLevel);
    int boneMeal = overflow / perMeal;
    if (boneMeal > 0) {
      composter.world().dropItem(composter.center().add(0D, 0.7D, 0D).position(),
          AdaptApi.platform().host().items().create(BONE_MEAL, boneMeal));
    }
    voidFx(player, composter, kinds);
    return Outcome.INSTANT;
  }

  /** A fold opens over the bin and the ender chest's compost drops through it. */
  private void voidFx(PlayerRef player, BlockRef composter, List<Id> kinds) {
    Loc mouth = composter.center().add(0D, HerbalismFlights.COMPOST_MOUTH, 0D);
    Loc fold = mouth.add(0D, FOLD_HEIGHT, 0D);
    Vec3 toBin = composter.center().position().subtract(player.location().position());
    double length = Math.hypot(toBin.x(), toBin.z());
    Vec3 direction = length < 1E-6D ? new Vec3(0D, 0D, 1D) : new Vec3(toBin.x() / length, 0D, toBin.z() / length);
    FxArgs.Builder args = FxArgs.builder().vector("direction", direction);
    for (int i = 0; i < kinds.size(); i++) {
      args.id("item" + i, kinds.get(i));
    }
    HerbalismFidelity.cue(this, composter.center(), "void_compost", args.build(), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.PORTAL, 8, 0D, HerbalismFlights.COMPOST_MOUTH + FOLD_HEIGHT, 0D, 0.3D, 0.2D)
            .sound(Sounds.BLOCK_ENDER_CHEST_OPEN, 0.4F, 1.4F));
    FlyInRig.fly(this, AdaptApi.platform().host().items().create(kinds.get(0), 1), fold, mouth, DROP, player,
        DisplayRig::fallbackViewer);
  }

  @ConfigDescription("Compost ordinary items from your ender chest. Extra full measures produce bone meal. Incomplete measures and special items stay in the chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most items drawn from the ender chest per cascade at levels 1, 2 and 3.", impact = "Higher values empty the chest of compost faster.")
    int[] itemsByLevel = {16, 32, 64};
    @ConfigDoc(value = "Items drawn for each composter level they fill.", impact = "Lower values fill the composter faster.")
    int itemsPerLevel = 2;
    @ConfigDoc(value = "Levels past full for each bone meal paid out.", impact = "Lower values pay more bone meal.")
    int levelsPerBoneMeal = 6;
  }
}
