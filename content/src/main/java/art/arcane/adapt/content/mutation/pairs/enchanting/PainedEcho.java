package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulReactiveDamage;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Enchanting leading TragOul, second ability: health your Will of Pain drains charges a book in your hands or hotbar. */
public final class PainedEcho extends PairAbility<PainedEcho.Config> {
  public PainedEcho(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_fungus"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healthPerChargeByLevel, level), 1), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!TragoulReactiveDamage.isActive() || e.damage() <= 0D || !(e.damager() instanceof PlayerRef player)
        || getActiveLevel(player) <= 0 || EnchantingPairKit.bookSlot(player) < 0) {
      return;
    }
    fire(player, e.entity(), player.location(), Mutations.farmed(player, e.entity()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    double charges = e.damage() / byLevel(getConfig().healthPerChargeByLevel, use.level());
    int gain = (int) Math.round(charges * getConfig().echoPerCharge);
    PlayerRef player = use.player();
    int slot = EnchantingPairKit.bookSlot(player);
    if (!EnchantingPairKit.chargeSlot(player, slot, Math.max(1, gain))) {
      return Outcome.MISSED;
    }
    EnchantingPairKit.feedBook(this, EnchantingDeclarations.CUE_FEED, e.entity().location().add(0, 1D, 0), player, slot, AdaptParticles.BLOOD_MOTE, AdaptParticles.BLOOD_MOTE, null, EnchantingCues.FEED_LIFT, EnchantingPairKit.NO_EXTRA,
        (FxEmitter fx) -> fx.particle(Particles.ENCHANT, 4, 0, 0, 0, 0.3D, 0.03D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Health your Will of Pain drains charges an enchanted book in your hands or hotbar.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health drained for one charge at levels 1, 2 and 3.", impact = "Lower values charge books faster.")
    double[] healthPerChargeByLevel = {2D, 1.5D, 1D};
    @ConfigDoc(value = "Echo of Knowledge points in one charge; 120 points raise one enchantment a level.", impact = "Higher values charge books faster.")
    double echoPerCharge = 5D;
  }
}
