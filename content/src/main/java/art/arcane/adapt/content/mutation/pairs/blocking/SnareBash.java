package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Blocking leading Hunter, second ability: a Bulwark Bash roots its target as a Snare Line hold does. */
public final class SnareBash extends ShieldAbility<SnareBash.Config> {
  public SnareBash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("string"), Hook.BASH);
    requires(BlockingBulwarkBash.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50D, 1), 1);
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, EntityDamageByEntityEvent hit) {
    fire(striker, target, null, false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || !target.isValid() || target.isDead()) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().holdTicksByLevel, use.level());
    AdaptAttributeService.get().applyTimed(target, getId().toString(), "root", Attributes.MOVEMENT_SPEED,
        HunterSnares.rootSpeedScalar(getConfig().rootAmplifier), AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
    AdaptApi.scheduler().runEntity(target, () -> target.setVelocity(Vec3.ZERO), 1);
    GuardFx.layer(target, LayerSpec.of(BlockingDeclarations.LAYER_SNARE).forTicks(ticks));
    cue(target.location().add(0, 0.2D, 0), new FxCue(BlockingDeclarations.CUE_SNARE, FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> {
      GearRigs.halo(this, target.location().add(0, 0.2D, 0), Vec3.UP, 0.9D, 0.35D, Id.minecraft("brown_wool"), 10, FxKind.AESTHETIC, use.player(),
          GearRigs.FALLBACK);
      fallback.sound(Sounds.BLOCK_TRIPWIRE_CLICK_ON, 0.8F, 0.8F);
    });
    return Outcome.lasting(target, ticks);
  }

  @ConfigDescription("A Bulwark Bash roots the mob it strikes in place for a moment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the bashed mob is held at levels 1, 2 and 3.", impact = "Higher values hold it longer.")
    int[] holdTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Root strength as Snare Line's amplifier; 6 or more stops it entirely.", impact = "Higher values slow the held mob more.")
    int rootAmplifier = 6;
  }
}
