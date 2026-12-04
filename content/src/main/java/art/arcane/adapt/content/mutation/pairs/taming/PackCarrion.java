package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.fx.NatureLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Taming leading Tragoul, first ability: a kill by one of your pets sets off Corpse Explosion at the corpse, and the
 * pet heals for part of what the blast deals.
 */
public final class PackCarrion extends PairAbility<PackCarrion.Config> {
  private static final Rgb BLOOD = Rgb.of(0x8A1A1A);
  public PackCarrion(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_meal"));
    requires(PlagueNova.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().blastShareByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().healShareByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    if (e.platformCancelled()) {
      return;
    }
    LivingRef pet = PetEvents.killer(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner == null || !PetEvents.petKill(e, owner) || getActiveLevel(owner) <= 0 || novaLevel(owner) <= 0) {
      return;
    }
    fire(owner, null, e.entity().location(), Mutations.farmed(owner, e.entity()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    PlagueNova nova = PairAbility.owned(PlagueNova.ID, PlagueNova.class);
    LivingRef pet = e == null ? null : PetEvents.killer(e);
    PlayerRef owner = use.player();
    int novaLevel = novaLevel(owner);
    if (e == null || nova == null || pet == null || novaLevel <= 0) {
      return Outcome.MISSED;
    }
    LivingRef corpse = e.entity();
    double maxHealth = corpse.attributeValue(Attributes.MAX_HEALTH);
    double full = Math.min(nova.getConfig().novaMaxDamage, nova.getConfig().novaBaseDamage
        + ((Double.isNaN(maxHealth) ? 20D : maxHealth) * nova.getVictimHealthFraction(novaLevel)));
    double damage = full * byLevel(getConfig().blastShareByLevel, use.level());
    double radius = nova.getNovaRadius(novaLevel);
    Loc center = corpse.location();
    double dealt = 0D;
    int hit = 0;
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (hit >= nova.getConfig().novaMaxTargets) {
        break;
      }
      if (entity instanceof LivingRef living && entity != corpse && !living.isDead() && entity.has(EntityTrait.ENEMY)
          && !(entity instanceof PlayerRef) && !PetEvents.ownedBy(entity, owner)
          && living.location().distanceSquared(center) <= radius * radius && canPVE(owner, living)) {
        double before = living.health();
        living.damage(damage, pet);
        dealt += Math.max(0D, before - living.health());
        hit++;
      }
    }
    if (hit == 0) {
      return Outcome.MISSED;
    }
    pet.heal(dealt * byLevel(getConfig().healShareByLevel, use.level()));
    GuardFx.shock(center, radius, 0.7D, owner);
    GuardFx.tether(this, corpse, pet, TamingDeclarations.CUE_TETHER, BLOOD, owner, (FxEmitter none) -> {
    });
    cue(center.add(0, 0.5D, 0), new FxCue(TamingDeclarations.CUE_CARRION_FEAST,
            FxArgs.builder().number("radius", radius).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> NatureLooks.creepRig(this, center, 0.3D, radius * 0.6D, 20, Id.minecraft("red_carpet"),
            FxKind.AESTHETIC, owner));
    return Outcome.INSTANT;
  }

  private static int novaLevel(PlayerRef owner) {
    PlagueNova nova = PairAbility.owned(PlagueNova.ID, PlagueNova.class);
    return nova == null || !nova.isEnabled() ? 0 : nova.getActiveLevel(owner);
  }

  @ConfigDescription("Your pets' kills set off your Corpse Explosion, and the pet heals from the blast.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your Corpse Explosion damage at levels 1, 2 and 3.", impact = "Higher values make the pet's blast hit harder.")
    double[] blastShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Share of the blast's damage the pet heals at levels 1, 2 and 3.", impact = "Higher values heal the pet more.")
    double[] healShareByLevel = {0.5D, 0.75D, 1D};
  }
}
