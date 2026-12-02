package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneBrineSkin;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneOxygen;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.adaptation.taming.TamingMountedTactics;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDismountEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Set;

/**
 * Taming leading Seaborne, first ability: your horse type mounts swim well and never throw you in deep water; from
 * level 2 your pets breathe underwater, and at level 3 they heal with Brine Skin's regeneration in water or rain.
 */
public final class SeaLegs extends PairAbility<SeaLegs.Config> {
  private static final Set<Id> HORSES = Set.of(Id.minecraft("horse"), Id.minecraft("donkey"), Id.minecraft("mule"),
      Id.minecraft("skeleton_horse"), Id.minecraft("zombie_horse"), Id.minecraft("camel"));
  private static final Id REGENERATION = Id.minecraft("regeneration");

  public SeaLegs(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
    setInterval(500);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().swimShareByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false));
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDismountEvent e) {
    if (e.isCancellable() && e.entity() instanceof PlayerRef player && e.dismounted().isInWater() && !player.isSneaking()
        && HORSES.contains(e.dismounted().type()) && PetEvents.ownedBy(e.dismounted(), player) && getActiveLevel(player) > 0
        && PetEvents.level(TamingMountedTactics.ID, player) > 0) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    boolean acted = false;
    if (player.vehicle() instanceof LivingRef mount && mount.isInWater() && HORSES.contains(mount.type())
        && PetEvents.ownedBy(mount, player) && PetEvents.level(TamingMountedTactics.ID, player) > 0) {
      Vec3 look = player.location().direction().withY(0);
      if (GuardFx.grant(player, TamingDeclarations.KERNEL_SWIM, level)) {
        acted = true;
      } else if (look.lengthSquared() > 1.0E-4D) {
        Vec3 swim = look.normalize().multiply(getConfig().swimSpeed * byLevel(getConfig().swimShareByLevel, level));
        mount.setVelocity(swim.withY(Math.max(mount.velocity().y(), getConfig().floatSpeed)));
        acted = true;
      }
    }
    if (level >= getConfig().breathLevel && PetEvents.level(SeaborneOxygen.ID, player) > 0) {
      for (LivingRef pet : TamePets.near(player, getConfig().petRadius)) {
        if (pet.isInWater()) {
          pet.setRemainingAir(pet.maximumAir());
          if (level >= getConfig().regenLevel && PetEvents.level(SeaborneBrineSkin.ID, player) > 0) {
            pet.addEffect(EffectInstance.of(REGENERATION, getConfig().regenTicks, 0).withParticles(false));
          }
          acted = true;
        }
      }
    }
    return acted ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Your horses swim and keep you on in deep water; your pets breathe and heal in water.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Swim speed as a share of the full swim speed at levels 1, 2 and 3.", impact = "Higher values swim faster.")
    double[] swimShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Full swim speed of a mount, in blocks per tick.", impact = "Higher values swim faster.")
    double swimSpeed = 0.3D;
    @ConfigDoc(value = "Upward speed that keeps a swimming mount's head above water.", impact = "Higher values float higher.")
    double floatSpeed = 0.05D;
    @ConfigDoc(value = "Ability level from which pets breathe underwater.", impact = "Lower values grant it sooner.")
    int breathLevel = 2;
    @ConfigDoc(value = "Ability level from which pets in water get Brine Skin's regeneration.", impact = "Lower values grant it sooner.")
    int regenLevel = 3;
    @ConfigDoc(value = "Ticks each refresh of the regeneration lasts.", impact = "Higher values heal longer.")
    int regenTicks = 40;
    @ConfigDoc(value = "Radius around you in which pets breathe and heal, in blocks.", impact = "Higher values reach farther pets.")
    double petRadius = 24D;
  }
}
