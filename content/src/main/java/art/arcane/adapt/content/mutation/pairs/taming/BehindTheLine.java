package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.PetFx;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/**
 * Taming leading Blocking, third ability: Last Breath sets your pet down behind your shield instead of beside you, and
 * if you are blocking when it lands it heals at once.
 */
public final class BehindTheLine extends PairAbility<BehindTheLine.Config> {
  private static final int GUARDED_TICKS = 60;
  public BehindTheLine(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_door"));
    requires(BloodBond.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healByLevel, level), 0), 1);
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
    if (owner != null && getActiveLevel(owner) > 0) {
      fire(owner, null, pet.location(), false, pet);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef pet = context(LivingRef.class);
    PlayerRef player = use.player();
    Loc behind = behind(player);
    if (pet == null || behind == null) {
      return Outcome.MISSED;
    }
    double heal = byLevel(getConfig().healByLevel, use.level());
    AdaptApi.scheduler().runEntity(pet, () -> {
      PetFx.arrive(behind, TamingDeclarations.CUE_RECALL);
      GuardFx.layer(pet, LayerSpec.of(TamingDeclarations.LAYER_GUARDED).forTicks(GUARDED_TICKS));
      pet.teleport(behind, TeleportCause.PLUGIN);
      if (player.isHandRaised() && BlockingShields.isShield(player.activeItem())) {
        pet.heal(heal);
      }
    }, getConfig().delayTicks);
    return Outcome.INSTANT;
  }

  /** A standing spot two blocks behind where the player faces, or null when none is free. */
  private @Nullable Loc behind(PlayerRef player) {
    Vec3 facing = player.location().direction().withY(0);
    if (facing.lengthSquared() < 1.0E-4D) {
      return null;
    }
    Vec3 back = facing.normalize().multiply(-getConfig().distance);
    Loc spot = player.location().add(back.x(), 0D, back.z());
    BlockRef feet = spot.world().blockAt(spot);
    BlockRef head = spot.world().blockAt(spot.add(0, 1, 0));
    BlockRef ground = spot.world().blockAt(spot.add(0, -1, 0));
    return feet.isPassable() && head.isPassable() && ground.isSolid() ? spot : null;
  }

  @ConfigDescription("Last Breath sets your pet down behind your shield, healing it if you block.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health the pet heals when you are blocking as it lands, at levels 1, 2 and 3.", impact = "Higher values heal saved pets more.")
    double[] healByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "How far behind you the pet is set down, in blocks.", impact = "Higher values put it farther back.")
    double distance = 2D;
    @ConfigDoc(value = "Ticks after the save the pet is moved, so it lands after Last Breath's own recall.", impact = "Raise it if pets end up beside you.")
    long delayTicks = 3L;
  }
}
