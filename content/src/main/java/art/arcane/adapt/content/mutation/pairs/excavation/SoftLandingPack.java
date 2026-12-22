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
 * Excavation leading Taming, third ability: nearby pets land safely even on rock. Soft Fall adds protection on soil.
 */
public final class SoftLandingPack extends PairAbility<SoftLandingPack.Config> {
  public SoftLandingPack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().protectionByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.damage() <= 0D || e.cause() != DamageCause.FALL || !(e.entity() instanceof LivingRef pet) || pet instanceof PlayerRef) {
      return;
    }
    UUID ownerId = pet.tameOwner();
    if (ownerId == null) {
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
    if (e == null || use.target() == null) {
      return Outcome.MISSED;
    }
    double cut = byLevel(getConfig().protectionByLevel, use.level());
    if (softFall != null && softFall.isEnabled() && softGround(use.target())) {
      int softLevel = softFall.getActiveLevel(use.player());
      if (softLevel > 0) {
        cut += (1D - cut) * softFall.getReduction(softLevel) * byLevel(getConfig().shareByLevel, use.level());
      }
    }
    cut = Math.clamp(cut, 0D, 1D);
    double prevented = e.damage() * cut;
    double left = e.damage() - prevented;
    if (left <= 0.01D) {
      e.setCancelled(true);
    } else {
      e.setDamage(left);
    }
    BlockRef feet = use.target().world().blockAt(use.target().location());
    Id ground = ExcavationSoftFall.isSoftGround(feet.type()) ? feet.type() : feet.relative(BlockFace.DOWN).type();
    ExcavationSoftFall.cushion(this, use.target().location(), ground, left <= 0.01D, prevented,
        "soft_cushion", use.player());
    return Outcome.INSTANT;
  }

  private static boolean softGround(LivingRef pet) {
    BlockRef feet = pet.world().blockAt(pet.location());
    return ExcavationSoftFall.isSoftGround(feet.type()) || ExcavationSoftFall.isSoftGround(feet.relative(BlockFace.DOWN).type());
  }

  @ConfigDescription("Nearby pets take less fall damage on any surface, with extra protection from Soft Fall on soft ground. Rank III prevents the fall damage entirely.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of pet fall damage prevented on all ground at levels 1, 2 and 3.", impact = "Higher values protect nearby pets even on stone.")
    double[] protectionByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Share of your Soft Fall cut your pets get at levels 1, 2 and 3.", impact = "Higher values protect pets more.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Blocks from you a pet can be and still be covered.", impact = "Higher values cover pets farther away.")
    double ownerRadius = 32D;
  }
}
