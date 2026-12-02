package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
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
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Taming, third ability: when Last Breath saves a pet, a Healing or Regeneration potion you brewed is
 * taken from your inventory and used on it. Last Breath cancels the killing hit and leaves the pet at one health;
 * that is the save this listens for.
 */
public final class SavingDraught extends PairAbility<SavingDraught.Config> {
  private static final List<Id> TONICS = List.of(Brews.INSTANT_HEALTH, Brews.REGENERATION);
  private final Map<UUID, Long> readyAt = new ConcurrentHashMap<>();

  public SavingDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glistering_melon_slice"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().perPetMillisByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityDamageEvent e) {
    if (!e.isCancelled() || e.damage() > 0D || !(e.entity() instanceof LivingRef pet) || pet.health() > 1.0001D) {
      return;
    }
    UUID ownerId = pet.tameOwner();
    PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    if (owner == null || getActiveLevel(owner) <= 0 || !TamePets.isOwnedPet(pet, ownerId)
        || readyAt.getOrDefault(pet.uuid(), 0L) > System.currentTimeMillis()) {
      return;
    }
    fire(owner, null, pet.location(), false, new Saved(pet));
  }

  @Override
  public Outcome run(BlockUse use) {
    Saved saved = context(Saved.class);
    PlayerRef owner = use.player();
    if (saved == null) {
      return Outcome.MISSED;
    }
    LivingRef pet = saved.pet();
    int slot = Brews.findBrew(owner, owner.inventory().size(),
        (List<EffectInstance> effects) -> Brews.carries(effects, TONICS));
    if (slot < 0) {
      return Outcome.MISSED;
    }
    List<EffectInstance> effects = Brews.effects(owner.inventory().item(slot));
    Brews.fly(owner.inventory().item(slot), owner.location().add(0D, 1D, 0D), pet);
    Brews.useUp(owner, slot);
    pet.heal(byLevel(getConfig().healByLevel, use.level()));
    for (EffectInstance effect : effects) {
      if (Brews.REGENERATION.equals(effect.type())) {
        Brews.give(pet, effect);
      }
    }
    readyAt.values().removeIf((Long at) -> at < System.currentTimeMillis());
    readyAt.put(pet.uuid(), System.currentTimeMillis() + byLevel(getConfig().perPetMillisByLevel, use.level()));
    cue(pet.location().add(0D, 0.8D, 0D), FxCue.of(BrewingDeclarations.Cues.BOTTLE_SHATTER), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> fallback
        .particle(Particles.HEART, 5, 0.3D, 0.3D, 0.3D, 0D, 0D));
    return Outcome.INSTANT;
  }

  private record Saved(LivingRef pet) {
  }

  @ConfigDescription("When Last Breath saves a pet, a healing brew of yours from your inventory is used on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health the potion gives the saved pet at levels 1, 2 and 3.", impact = "Higher values bring the pet back stronger.")
    double[] healByLevel = {4D, 8D, 12D};
    @ConfigDoc(value = "Time before the same pet can be dosed again, at levels 1, 2 and 3, in milliseconds.", impact = "Lower values let one pet be saved by potions more often.")
    long[] perPetMillisByLevel = {180_000L, 120_000L, 60_000L};
  }
}
