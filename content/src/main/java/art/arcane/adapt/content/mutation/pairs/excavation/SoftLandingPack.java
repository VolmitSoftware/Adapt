package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.UUID;

/**
 * Excavation leading Taming, third ability: Soft Fall covers your pets too. A pet near you that lands on soft ground
 * takes a share of your own Soft Fall cut off the fall.
 */
public final class SoftLandingPack extends PairAbility<SoftLandingPack.Config> {
  public SoftLandingPack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
    requires(ExcavationSoftFall.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof LivingRef pet) || pet instanceof PlayerRef) {
      return;
    }
    UUID ownerId = pet.tameOwner();
    if (ownerId == null || !softGround(pet)) {
      return;
    }
    for (PlayerRef owner : pet.world().players()) {
      if (owner.uuid().equals(ownerId) && owner.location().distance(pet.location()) <= getConfig().ownerRadius
          && getActiveLevel(owner) > 0) {
        fire(owner, pet, pet.location(), false, e);
        return;
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    ExcavationSoftFall softFall = PairAbility.owned(ExcavationSoftFall.ID, ExcavationSoftFall.class);
    int softLevel = softFall == null || !softFall.isEnabled() ? 0 : softFall.getActiveLevel(use.player());
    if (e == null || softLevel <= 0) {
      return Outcome.MISSED;
    }
    double cut = softFall.getReduction(softLevel) * byLevel(getConfig().shareByLevel, use.level());
    double left = e.damage() * (1D - cut);
    if (left <= 0.01D) {
      e.setCancelled(true);
    } else {
      e.setDamage(left);
    }
    if (use.target() != null) {
      BlockRef feet = use.target().world().blockAt(use.target().location());
      Id ground = ExcavationSoftFall.isSoftGround(feet.type()) ? feet.type() : feet.relative(BlockFace.DOWN).type();
      ExcavationSoftFall.cushion(this, use.target().location(), ground, left <= 0.01D, "soft_cushion", use.player());
    }
    return Outcome.INSTANT;
  }

  private static boolean softGround(LivingRef pet) {
    BlockRef feet = pet.world().blockAt(pet.location());
    return ExcavationSoftFall.isSoftGround(feet.type()) || ExcavationSoftFall.isSoftGround(feet.relative(BlockFace.DOWN).type());
  }

  @ConfigDescription("Your pets get a share of your Soft Fall cut on soft ground.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your Soft Fall cut your pets get at levels 1, 2 and 3.", impact = "Higher values protect pets more.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Blocks from you a pet can be and still be covered.", impact = "Higher values cover pets farther away.")
    double ownerRadius = 32D;
  }
}
