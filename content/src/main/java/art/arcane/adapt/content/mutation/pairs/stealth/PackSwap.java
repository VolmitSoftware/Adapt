package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;

/**
 * Stealth leading Taming, second ability: with no decoy standing, the swap hands key while sneaking makes a Decoy Swap
 * with your nearest pet instead, so you appear where it was and it takes your place.
 */
public final class PackSwap extends PairAbility<PackSwap.Config> {
  private Subscription swapKey = Subscription.NONE;

  public PackSwap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (!e.isCancelled() && player.isSneaking() && BindingRoute.vanilla(player, StealthDeclarations.PACK_SWAP)
        && swapWithPet(player)) {
      e.setCancelled(true);
    }
  }

  @Override
  protected void onRuntimeActivated() {
    swapKey = BindingRoute.on(this, StealthDeclarations.PACK_SWAP, this::swapWithPet);
  }

  @Override
  public void unregister() {
    swapKey.cancel();
    super.unregister();
  }

  private boolean swapWithPet(PlayerRef player) {
    if (getActiveLevel(player) <= 0 || StealthKit.decoy(player) != null) {
      return false;
    }
    List<LivingRef> pets = StealthKit.pets(player, byLevel(getConfig().rangeByLevel, getActiveLevel(player)), 1);
    return !pets.isEmpty() && fire(player, pets.getFirst(), pets.getFirst().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef pet = use.target();
    if (pet == null || !pet.isValid() || !canInteract(player, pet.location())) {
      return Outcome.MISSED;
    }
    Loc mine = player.location();
    Loc theirs = pet.location().withRotation(mine.yaw(), mine.pitch());
    if (!StealthFx.blink(player, theirs)) {
      player.teleport(theirs, TeleportCause.PLUGIN);
    }
    pet.teleport(mine, TeleportCause.PLUGIN);
    StealthFx.swapped(this, player, mine, theirs, (FxEmitter fx) -> fx.burst(Particles.REVERSE_PORTAL, 10, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("The swap hands key while sneaking swaps you with your nearest pet when no decoy stands.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach in blocks of the pet you can swap with at levels 1, 2 and 3.", impact = "Higher values swap with pets farther away.")
    double[] rangeByLevel = {16D, 24D, 32D};

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 1_000L, 1_000L};
    }
  }
}
