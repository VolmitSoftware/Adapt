package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.UUID;

/** Blocking leading Taming, second ability: sneak behind your shield and part of the damage your nearby pets take lands on it. */
public final class PetInterpose extends PairAbility<PetInterpose.Config> {
  private static final Id GLASS = Id.minecraft("light_blue_stained_glass");

  public PetInterpose(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof LivingRef pet) || pet instanceof PlayerRef || e.damage() <= 0D) {
      return;
    }
    UUID ownerId = pet.tameOwner();
    PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    if (owner != null && TamePets.isOwnedPet(pet, ownerId) && guards(owner, pet)) {
      fire(owner, pet, null, false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    LivingRef victim = use.target();
    PlayerRef guard = use.player();
    if (e == null || victim == null || e.damage() <= 0D) {
      return Outcome.MISSED;
    }
    double taken = e.damage() * byLevel(getConfig().shareByLevel, use.level());
    if (!ShieldAbility.Guard.takeOnShield(this, guard, taken)) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() - taken);
    FxArgs.Builder args = FxArgs.builder().entity("pet", victim.uuid()).number("tall", victim.height()).number("wide", victim.width());
    Loc petFeet = victim.location();
    Vec3 threat = guard.location().position().subtract(petFeet.position()).withY(0);
    if (e instanceof EntityDamageByEntityEvent byEntity && byEntity.damager() != null) {
      Vec3 from = byEntity.damager().location().position();
      args.vector("from", from);
      threat = from.subtract(petFeet.position()).withY(0);
    }
    Vec3 out = threat.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : threat.normalize();
    Loc flank = petFeet.add(out.multiply(victim.width() * 0.5D + 0.1D)).add(0D, victim.height() * 0.5D, 0D);
    Vec3 flankOffset = flank.position().subtract(guard.location().position());
    GuardFx.cue(this, (EntityRef) guard, BlockingDeclarations.CUE_PET_INTERPOSE, args.build(), FxPriority.COMBAT, guard,
        (FxEmitter emitter) -> emitter
            .particle(GuardFx.crack(GLASS), 4, flankOffset.x(), flankOffset.y(), flankOffset.z(), 0.2D, 0.05D)
            .sound(Sounds.ITEM_SHIELD_BLOCK, 0.5F, 1.2F));
    GuardFx.packCard(this, flank, guard, PackLook.WARD, SkillMaterial.BLOCKING_GLASS, 0.6D, GuardFx.facing(out), 4,
        (PlayerRef viewer) -> true);
    return Outcome.INSTANT;
  }

  private boolean guards(PlayerRef guard, LivingRef victim) {
    int level = getActiveLevel(guard);
    double range = byLevel(getConfig().rangeByLevel, level);
    return level > 0 && guard.isOnline() && ShieldAbility.Guard.inStance(guard) && guard.location().sameWorld(victim.location())
        && guard.location().distanceSquared(victim.location()) <= range * range;
  }

  @ConfigDescription("Sneak while blocking and part of the damage your nearby pets take lands on your shield.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a pet's hit your shield takes at levels 1, 2 and 3.", impact = "Higher values take more of the hit on your shield.")
    double[] shareByLevel = {0.4D, 0.55D, 0.7D};
    @ConfigDoc(value = "Blocks from you a pet is covered at levels 1, 2 and 3.", impact = "Higher values cover from farther away.")
    double[] rangeByLevel = {8D, 12D, 16D};
  }
}
