package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.PetFx;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** Taming leading Seaborne, third ability: a kill your pet lands in water gives you Dolphin's Grace and Conduit Power. */
public final class DrownedGlory extends PairAbility<DrownedGlory.Config> {
  private static final Id DOLPHINS_GRACE = Id.minecraft("dolphins_grace");
  private static final Id CONDUIT_POWER = Id.minecraft("conduit_power");

  public DrownedGlory(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nautilus_shell"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().ticksByLevel, level) * 50D, 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef pet = PetEvents.killer(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner != null && (e.entity().isInWater() || pet.isInWater()) && getActiveLevel(owner) > 0) {
      fire(owner, pet, owner.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = byLevel(getConfig().ticksByLevel, use.level());
    player.addEffect(EffectInstance.of(DOLPHINS_GRACE, ticks, 0));
    player.addEffect(EffectInstance.of(CONDUIT_POWER, ticks, 0));
    LivingRef pet = use.target();
    for (LivingRef companion : TamePets.near(player, getConfig().packRadius)) {
      if (companion.isValid() && !companion.isDead()) {
        companion.addEffect(EffectInstance.of(Id.minecraft("water_breathing"), ticks, 0));
        companion.addEffect(EffectInstance.of(Id.minecraft("speed"), ticks, 1));
      }
    }
    Loc feet = player.location().add(0, 0.3D, 0);
    Loc from = pet == null ? player.location().add(0, 1, 0) : pet.location().add(0, 0.5D, 0);
    boolean petWet = pet != null && pet.isInWater();
    boolean ownerWet = player.isInWater();
    FxArgs args = FxArgs.builder(PetFx.span(from, feet)).flag("pet_wet", petWet).flag("owner_wet", ownerWet).build();
    GuardFx.cue(this, from, TamingDeclarations.CUE_BUBBLE_TRAIL, args, FxPriority.COMBAT, player, (FxEmitter fallback) -> {
      fallback.particle(petWet ? Particles.BUBBLE : Particles.SPLASH, 6, 0D, 0D, 0D, 0.3D, 0D);
      if (ownerWet && feet.sameWorld(from)) {
        fallback.particle(Particles.BUBBLE, 6, feet.x() - from.x(), feet.y() - from.y(), feet.z() - from.z(), 0.3D, 0D);
      }
    });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your pets' kills in water give you Dolphin's Grace and Conduit Power.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Duration of both effects at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the effects longer.")
    int[] ticksByLevel = {100, 160, 240};
    @ConfigDoc(value = "Range in blocks for the pack's breathing and speed effects.", impact = "Higher values protect pets farther from the owner.")
    double packRadius = 16D;
  }
}
