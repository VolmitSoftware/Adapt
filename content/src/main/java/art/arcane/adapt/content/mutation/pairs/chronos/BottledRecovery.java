package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Chronos leading Taming, third ability: a chrono bottle used on your pet spends stored time healing it. */
public final class BottledRecovery extends PairAbility<BottledRecovery.Config> {
  public BottledRecovery(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glistering_melon_slice"));
    requires(ChronosTimeInABottle.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().secondsPerHealthByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || e.hand() != Hand.MAIN_HAND || !(e.clicked() instanceof LivingRef pet)
        || !ChronosHourglassGuard.isOwnPet(pet, player.uuid()) || pet.health() >= pet.maxHealth()
        || AuraKit.stored(player, Hand.MAIN_HAND) <= 0D || getActiveLevel(player) <= 0 || !AuraKit.bottles(player)) {
      return;
    }
    if (fire(player, null, pet.location(), false, pet)) {
      e.setCancelled(true);
      UseDebounce.bound(e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef pet = context(LivingRef.class);
    PlayerRef player = use.player();
    if (pet == null) {
      return Outcome.MISSED;
    }
    double perHealth = byLevel(getConfig().secondsPerHealthByLevel, use.level());
    double heal = Math.min(pet.maxHealth() - pet.health(), AuraKit.stored(player, Hand.MAIN_HAND) / perHealth);
    if (heal <= 0D || !AuraKit.spend(player, Hand.MAIN_HAND, heal * perHealth)) {
      return Outcome.MISSED;
    }
    pet.heal(heal);
    ChronosTimeInABottle.entityUseFx(this, pet.location().add(0D, 1D, 0D), player);
    ChronosFidelity.accent(this, pet, ChronosCues.SAND_POUR, FxArgs.EMPTY, player);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A chrono bottle used on your pet spends stored time healing it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Stored seconds spent per point of health at levels 1, 2 and 3.", impact = "Lower values heal more per bottle.")
    double[] secondsPerHealthByLevel = {5D, 4D, 3D};
  }
}
