package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.adaptation.taming.PetFx;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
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
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/** Taming leading Hunter, third ability: when Last Breath saves one of your pets, Adrenaline fires as if you were at half health. */
public final class WoundedPack extends PairAbility<WoundedPack.Config> {
  private final Map<UUID, Long> frenzyUntil = playerState();

  public WoundedPack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
    requires(BloodBond.ID, BloodFrenzy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().millisByLevel, level), 0), 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void onSave(EntityDamageEvent e) {
    if (!PetEvents.saved(e)) {
      return;
    }
    LivingRef pet = (LivingRef) e.entity();
    PlayerRef owner = PetEvents.owner(pet);
    if (owner != null && getActiveLevel(owner) > 0 && frenzy(owner) != null) {
      fire(owner, null, pet.location(), false, pet);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)) {
      return;
    }
    Long until = frenzyUntil.get(player.uuid());
    BloodFrenzy frenzy = until == null || until < System.currentTimeMillis() ? null : frenzy(player);
    if (frenzy != null) {
      e.setDamage(e.damage() * frenzy.getScale(frenzy.getActiveLevel(player), getConfig().healthShare));
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    frenzyUntil.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    frenzyUntil.put(player.uuid(), System.currentTimeMillis() + byLevel(getConfig().millisByLevel, use.level()));
    LivingRef pet = context(LivingRef.class);
    Loc from = pet == null ? player.location().add(0, 1, 0) : pet.location().add(0, 0.6D, 0);
    GuardFx.cue(this, from, TamingDeclarations.CUE_RED_PULSE, PetFx.span(from, player.location().add(0, 1, 0)),
        FxPriority.COMBAT, player, (FxEmitter fx) -> fx.burst(Particles.DAMAGE_INDICATOR, 6, 0.4D));
    return Outcome.INSTANT;
  }

  private static @Nullable BloodFrenzy frenzy(PlayerRef player) {
    BloodFrenzy frenzy = PairAbility.owned(BloodFrenzy.ID, BloodFrenzy.class);
    return frenzy != null && frenzy.isEnabled() && frenzy.getActiveLevel(player) > 0 ? frenzy : null;
  }

  @ConfigDescription("A Last Breath save on your pet sets off your Adrenaline as if you were at half health.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the Adrenaline lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the boost longer.")
    long[] millisByLevel = {6_000L, 8_000L, 10_000L};
    @ConfigDoc(value = "Health share the Adrenaline counts you at.", impact = "Lower values give a bigger boost.")
    double healthShare = 0.5D;
  }
}
