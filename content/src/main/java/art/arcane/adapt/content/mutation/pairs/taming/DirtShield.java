package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Taming leading Excavation, third ability: when Guardian Instinct sends a pet to take a shot for you, the pet kicks a
 * Clod Hurler clod back at the shooter.
 */
public final class DirtShield extends PairAbility<DirtShield.Config> {
  private static final Id CLOD = Id.minecraft("dirt");
  public DirtShield(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
    requires(BloodBond.ID, ExcavationClodHurler.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().clodDamageByLevel, level), 0), 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!PetEvents.intercepted(e) || getActiveLevel((PlayerRef) e.entity()) <= 0 || PetEvents.level(ExcavationClodHurler.ID, (PlayerRef) e.entity()) <= 0) {
      return;
    }
    LivingRef pet = PetEvents.interceptor((PlayerRef) e.entity());
    if (pet != null) {
      fire((PlayerRef) e.entity(), null, pet.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef pet = PetEvents.interceptor(use.player());
    if (e == null || pet == null || !(e.damager() instanceof ProjectileRef shot) || !(shot.shooter() instanceof LivingRef shooter)
        || shooter == use.player() || shooter.isDead() || !shooter.location().sameWorld(pet.location())
        || shooter.location().distanceSquared(pet.location()) > getConfig().reach * getConfig().reach
        || !canDamageTarget(use.player(), shooter)) {
      return Outcome.MISSED;
    }
    double clod = byLevel(getConfig().clodDamageByLevel, use.level());
    if (GuardFx.lob(pet, AdaptApi.platform().host().items().blockState(CLOD), pet.location().add(0, 0.5D, 0), shooter,
        (EntityRef struck) -> shooter.damage(clod, pet))) {
      return Outcome.INSTANT;
    }
    shooter.damage(clod, pet);
    Loc to = shooter.location().add(0, shooter.height() * 0.5D, 0);
    Looks.tether(this, pet.location().add(0, 0.5D, 0), to, 6, Rgb.of(0x7A5A3A), FxKind.AESTHETIC, use.player());
    return Outcome.INSTANT;
  }

  @ConfigDescription("A pet taking a shot for you kicks a clod back at the shooter.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage of the clod at levels 1, 2 and 3.", impact = "Higher values hurt shooters more.")
    double[] clodDamageByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Farthest shooter the clod reaches, in blocks.", impact = "Higher values hit farther shooters.")
    double reach = 32D;
  }
}
