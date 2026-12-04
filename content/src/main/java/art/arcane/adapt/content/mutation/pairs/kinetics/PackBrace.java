package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsQuakeGuard;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

/** Kinetics leading Taming, third ability: Quake Guard's brace after a smash also goes to your pets nearby. */
public final class PackBrace extends PairAbility<PackBrace.Config> {
  private static final Id CUE_BRACE = Id.adapt("kinetics/pack_brace");
  private static final Id LAYER_BRACE = LayerLook.declare(Id.adapt("kinetics/pack_brace"), LayerLook.tint(Id.minecraft("stone"), 0xCCB0B0B0));
  public PackBrace(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_horse_armor"));
    requires(KineticsQuakeGuard.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0 && KineticsKit.learned(KineticsQuakeGuard.ID, p) > 0) {
      fire(p, null, p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    KineticsQuakeGuard guard = PairAbility.owned(KineticsQuakeGuard.ID, KineticsQuakeGuard.class);
    int guardLevel = KineticsKit.learned(KineticsQuakeGuard.ID, p);
    List<LivingRef> pets = KineticsKit.pets(p, p.location(), byLevel(getConfig().radiusByLevel, use.level()),
        KineticsKit.MAX_CREATURES);
    if (guard == null || guardLevel <= 0 || pets.isEmpty()) {
      return Outcome.MISSED;
    }
    double share = byLevel(getConfig().shareByLevel, use.level());
    long ticks = guard.getBraceTicks(guardLevel);
    AdaptAttributeService attributes = AdaptAttributeService.get();
    for (LivingRef pet : pets) {
      if (pet.hasAttribute(Attributes.KNOCKBACK_RESISTANCE)) {
        attributes.applyTimed(pet, getId().toString(), "pack-kb", Attributes.KNOCKBACK_RESISTANCE,
            guard.getKbResist(guardLevel) * share, AttributeOperation.ADD_VALUE, ticks);
      }
      if (pet.hasAttribute(Attributes.ARMOR_TOUGHNESS)) {
        attributes.applyTimed(pet, getId().toString(), "pack-tough", Attributes.ARMOR_TOUGHNESS,
            guard.getToughness(guardLevel) * share, AttributeOperation.ADD_VALUE, ticks);
      }
      if (LayerPort.current().available()) {
        LayerPort.current().show(pet, LayerSpec.of(LAYER_BRACE).forTicks((int) ticks));
      }
      cue(pet.location(), KineticsKit.cue(CUE_BRACE, this), FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter fx) -> MotionRigs.gust(this, pet.location(), 0.2D, 1.1D, 8, Rgb.of(0xE0D4BC), FxKind.AESTHETIC, p));
    }
    return Outcome.lasting(p, (int) ticks);
  }

  @ConfigDescription("Quake Guard's brace after a smash also goes to your pets nearby.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach to your pets at levels 1, 2 and 3, in blocks.", impact = "Higher values brace pets farther away.")
    double[] radiusByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Share of the brace your pets get at levels 1, 2 and 3.", impact = "Higher values make braced pets as steady as you.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
  }
}
