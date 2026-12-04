package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedSuckerPunch;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/** Taming leading Unarmed, third ability: when Last Breath saves one of your pets, your next bare hand hit is a Sucker Punch. */
public final class AvengedPet extends PairAbility<AvengedPet.Config> {
  private final Map<UUID, Long> chargedUntil = playerState();

  public AvengedPet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("blaze_rod"));
    requires(BloodBond.ID, UnarmedSuckerPunch.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().multiplierByLevel, level), 2), 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void onSave(EntityDamageEvent e) {
    if (!PetEvents.saved(e)) {
      return;
    }
    LivingRef pet = (LivingRef) e.entity();
    PlayerRef owner = PetEvents.owner(pet);
    if (owner != null && getActiveLevel(owner) > 0 && PetEvents.level(UnarmedSuckerPunch.ID, owner) > 0) {
      fire(owner, null, pet.location(), false, pet);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)
        || !player.inventory().mainHand().isEmpty()) {
      return;
    }
    Long until = chargedUntil.remove(player.uuid());
    GuardFx.hide(player, TamingDeclarations.LAYER_FISTS);
    int level = getActiveLevel(player);
    if (until != null && until >= System.currentTimeMillis() && level > 0) {
      e.setDamage(e.damage() * byLevel(getConfig().multiplierByLevel, level));
      cue(e.entity().location().add(0, 1, 0), new FxCue(TamingDeclarations.CUE_AVENGE_STRIKE,
              FxArgs.builder().vector("direction", player.location().direction()).build()),
          FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback.burst(Particles.CRIT, 10, 0.4D));
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    chargedUntil.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    chargedUntil.put(use.player().uuid(), System.currentTimeMillis() + getConfig().windowMillis);
    GuardFx.layer(use.player(), LayerSpec.of(TamingDeclarations.LAYER_FISTS).forTicks((int) (getConfig().windowMillis / 50L)));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Last Breath save on your pet charges your next bare hand hit as a Sucker Punch.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage multiplier of the charged punch at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] multiplierByLevel = {1.5D, 1.75D, 2D};
    @ConfigDoc(value = "How long the charge waits for your punch, in milliseconds.", impact = "Higher values give more time to land it.")
    long windowMillis = 5_000L;
  }
}
