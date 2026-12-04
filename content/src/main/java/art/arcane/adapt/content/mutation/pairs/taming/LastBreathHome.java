package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.GolemMending;
import art.arcane.adapt.content.adaptation.taming.PetFx;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * Taming leading Golemancy, third ability: when Last Breath saves one of your pets, it is sent to your nearest golem's
 * home instead of beside you, and Golem Mending heals it there.
 */
public final class LastBreathHome extends PairAbility<LastBreathHome.Config> {
  public LastBreathHome(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("red_bed"));
    requires(BloodBond.ID, GolemMending.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healPerSecondByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void onSave(EntityDamageEvent e) {
    if (!PetEvents.saved(e)) {
      return;
    }
    LivingRef pet = (LivingRef) e.entity();
    PlayerRef owner = PetEvents.owner(pet);
    if (owner != null && getActiveLevel(owner) > 0 && PetEvents.level(GolemMending.ID, owner) > 0) {
      fire(owner, null, pet.location(), false, pet);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef pet = context(LivingRef.class);
    Loc home = pet == null ? null : home(use.player(), pet.location());
    if (pet == null || home == null) {
      return Outcome.MISSED;
    }
    AdaptApi.scheduler().runEntity(pet, () -> pet.teleport(home, TeleportCause.PLUGIN), getConfig().delayTicks);
    double heal = byLevel(getConfig().healPerSecondByLevel, use.level());
    for (int second = 1; second <= getConfig().healSeconds; second++) {
      AdaptApi.scheduler().runEntity(pet, () -> {
        if (pet.isValid() && !pet.isDead()) {
          pet.heal(heal);
        }
      }, getConfig().delayTicks + (second * 20L));
    }
    PetFx.recall(this, pet.location().add(0, 1, 0), home, TamingDeclarations.CUE_RECALL, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.HAPPY_VILLAGER, 10, 0.5D));
    return Outcome.INSTANT;
  }

  /** The home of the owner's golem nearest to {@code near}, standing room above its block, or null. */
  private static @Nullable Loc home(PlayerRef owner, Loc near) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return null;
    }
    Loc best = null;
    double bestSquared = Double.MAX_VALUE;
    for (GolemHandle handle : registry.get().loadedOf(owner.uuid())) {
      MobRef golem = handle.entity();
      GolemAnchor anchor = handle.state().home();
      if (handle.isRetired() || golem == null || anchor == null) {
        continue;
      }
      WorldRef world = AdaptApi.platform().host().world(anchor.world());
      if (world == null) {
        continue;
      }
      Loc at = new Loc(world, anchor.x() + 0.5D, anchor.y() + 1D, anchor.z() + 0.5D);
      double distanceSquared = at.sameWorld(near) ? at.distanceSquared(near) : Double.MAX_VALUE / 2D;
      if (distanceSquared < bestSquared) {
        bestSquared = distanceSquared;
        best = at;
      }
    }
    return best;
  }

  @ConfigDescription("Pets Last Breath saves are sent to your nearest golem's home and mended there.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health healed each second at the home, at levels 1, 2 and 3.", impact = "Higher values mend saved pets faster.")
    double[] healPerSecondByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "Seconds the mending lasts.", impact = "Higher values heal saved pets longer.")
    int healSeconds = 10;
    @ConfigDoc(value = "Ticks after the save the pet is sent, so it lands after Last Breath's own recall.", impact = "Raise it if pets end up beside you.")
    long delayTicks = 3L;
  }
}
