package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.kinetics.KineticsRubberSoul;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Taming leading Kinetics, first ability: your pets bounce like Rubber Soul and take less fall damage, and a pet that
 * pounces from 3 or more blocks up hits like a small mace smash. Both need Rubber Soul learned, so the ability is left
 * out with it where the bounciness attribute is missing.
 */
public final class BouncingPack extends PairAbility<BouncingPack.Config> {
  private static final int SQUASH_TICKS = 6;
  public BouncingPack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("slime_ball"));
    requires(KineticsRubberSoul.ID);
    needs(PlatformNeed.nativeAttribute(Attributes.BOUNCINESS));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().fallCutByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().pounceBlocksByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled()) {
      return;
    }
    if (e.cause() == DamageCause.FALL) {
      PlayerRef owner = PetEvents.owner(e.entity());
      if (owner != null && getActiveLevel(owner) > 0 && PetEvents.level(KineticsRubberSoul.ID, owner) > 0) {
        fire(owner, null, e.entity().location(), false, e);
      }
      return;
    }
    if (e instanceof EntityDamageByEntityEvent bite) {
      LivingRef pet = PetEvents.biter(bite);
      PlayerRef owner = PetEvents.owner(pet);
      if (owner != null && pet.fallDistance() >= getConfig().pounceHeight && getActiveLevel(owner) > 0
          && PetEvents.level(KineticsRubberSoul.ID, owner) > 0) {
        fire(owner, null, e.entity().location(), false, e);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    if (e.cause() == DamageCause.FALL) {
      double left = e.damage() * (1D - byLevel(getConfig().fallCutByLevel, level));
      if (left <= 0.01D) {
        e.setCancelled(true);
      } else {
        e.setDamage(left);
      }
      e.entity().setVelocity(e.entity().velocity().withY(getConfig().bounce));
      GuardFx.layer(e.entity(), LayerSpec.of(TamingDeclarations.LAYER_SQUASH).forTicks(SQUASH_TICKS));
      cue(e.entity().location(), new FxCue(TamingDeclarations.CUE_PACK_BOUNCE, FxArgs.EMPTY),
          FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(),
          (FxEmitter fallback) -> fallback.burst(Particles.ITEM_SLIME, 6, 0.3D));
      return Outcome.INSTANT;
    }
    e.setDamage(e.damage() + (smash(byLevel(getConfig().pounceBlocksByLevel, level)) * getConfig().smashShare));
    GuardFx.shock(e.entity().location(), 1.5D, 0.4D, use.player());
    cue(e.entity().location(), new FxCue(TamingDeclarations.CUE_PACK_SMASH, FxArgs.EMPTY),
        FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback.burst(Particles.CRIT, 10, 0.4D));
    return Outcome.INSTANT;
  }

  /** A mace smash's bonus damage for a fall of {@code blocks}: 4 a block for the first 3, then 2 a block to 8, then 1. */
  static double smash(double blocks) {
    double first = Math.min(blocks, 3D) * 4D;
    double next = Math.max(0D, Math.min(blocks, 8D) - 3D) * 2D;
    double rest = Math.max(0D, blocks - 8D);
    return first + next + rest;
  }

  @ConfigDescription("Pets take less fall damage and bounce, and pounces from up high smash like a mace.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a pet's fall damage taken away at levels 1, 2 and 3.", impact = "Higher values protect falling pets more.")
    double[] fallCutByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Fall height in blocks a pounce counts as, at levels 1, 2 and 3.", impact = "Higher values make pounces smash harder.")
    double[] pounceBlocksByLevel = {3D, 5D, 7D};
    @ConfigDoc(value = "Height in blocks a pet must drop from for its bite to count as a pounce.", impact = "Lower values count shorter drops.")
    double pounceHeight = 3D;
    @ConfigDoc(value = "Share of a full mace smash a pounce deals, so a pet's smash stays small.", impact = "Higher values make pounces hit harder.")
    double smashShare = 0.4D;
    @ConfigDoc(value = "Upward speed a pet bounces with after a fall.", impact = "Higher values bounce higher.")
    double bounce = 0.35D;
  }
}
