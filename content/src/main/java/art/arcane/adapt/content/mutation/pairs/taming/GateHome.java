package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.rift.RiftGate;
import art.arcane.adapt.content.adaptation.taming.PetFx;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.item.BoundEyeOfEnder;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Rift, third ability: a pet Last Breath saves is sent to the spot your bound Rift Gate eye points at
 * instead of beside you, out of the fight.
 */
public final class GateHome extends PairAbility<GateHome.Config> {
  private final Map<UUID, Long> sentAt = new ConcurrentHashMap<>();

  public GateHome(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("obsidian"));
    requires(BloodBond.ID, RiftGate.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().petGapMillisByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    sentAt.clear();
    super.unregister();
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void onSave(EntityDamageEvent e) {
    if (!PetEvents.saved(e)) {
      return;
    }
    LivingRef pet = (LivingRef) e.entity();
    PlayerRef owner = PetEvents.owner(pet);
    if (owner != null && getActiveLevel(owner) > 0 && PetEvents.level(RiftGate.ID, owner) > 0) {
      fire(owner, null, pet.location(), false, pet);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef pet = context(LivingRef.class);
    Loc gate = gate(use.player());
    long now = System.currentTimeMillis();
    Long last = pet == null ? null : sentAt.get(pet.uuid());
    if (pet == null || gate == null || (last != null && now - last < byLevel(getConfig().petGapMillisByLevel, use.level()))) {
      return Outcome.MISSED;
    }
    sentAt.put(pet.uuid(), now);
    Loc home = gate.add(0.5D, 1D, 0.5D);
    AdaptApi.scheduler().runEntity(pet, () -> pet.teleport(home, TeleportCause.PLUGIN), getConfig().delayTicks);
    GuardFx.cue(this, pet.location().add(0, 1, 0), TamingDeclarations.CUE_RIFT_TEAR,
        FxArgs.builder().vector("to", home.position()).build(), FxPriority.TRANSITION, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.PORTAL, 16, 0.5D));
    PetFx.arrive(home, TamingDeclarations.CUE_RIFT_TEAR);
    return Outcome.INSTANT;
  }

  /** Where the first bound ender eye in the player's inventory points, or null. */
  private static @Nullable Loc gate(PlayerRef player) {
    for (ItemRef stack : player.inventory().contents()) {
      if (stack != null && !stack.isEmpty() && BoundEyeOfEnder.isBound(stack)) {
        Loc at = BoundEyeOfEnder.getLocation(stack);
        if (at != null && at.world() != null) {
          return at;
        }
      }
    }
    return null;
  }

  @ConfigDescription("Pets Last Breath saves are sent to your bound Rift Gate eye's spot.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time before the same pet is sent home again, at levels 1, 2 and 3, in milliseconds.", impact = "Lower values send the same pet more often.")
    long[] petGapMillisByLevel = {300_000L, 180_000L, 120_000L};
    @ConfigDoc(value = "Ticks after the save the pet is sent, so it lands after Last Breath's own recall.", impact = "Raise it if pets end up beside you.")
    long delayTicks = 3L;
  }
}
