package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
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
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.stealth.StealthSmokePellet;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Taming leading Stealth, third ability: when one of your pets takes an arrow for you with Guardian Instinct, it bursts
 * into a Smoke Pellet cloud and you slip from sight inside it.
 */
public final class CoveringSmoke extends PairAbility<CoveringSmoke.Config> {
  public CoveringSmoke(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gunpowder"));
    requires(BloodBond.ID, StealthSmokePellet.ID);
  }

  private static final Id INVISIBILITY = Id.minecraft("invisibility");

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().cloudTicksByLevel, level) * 50D, 0), 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!PetEvents.intercepted(e) || getActiveLevel((PlayerRef) e.entity()) <= 0 || PetEvents.level(StealthSmokePellet.ID, (PlayerRef) e.entity()) <= 0) {
      return;
    }
    LivingRef pet = PetEvents.interceptor((PlayerRef) e.entity());
    if (pet != null) {
      fire((PlayerRef) e.entity(), null, pet.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef pet = PetEvents.interceptor(use.player());
    PlayerRef player = use.player();
    if (pet == null) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().cloudTicksByLevel, use.level());
    player.addEffect(EffectInstance.of(INVISIBILITY, ticks, 0).withParticles(false));
    double radius = getConfig().loseRadius;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (entity instanceof MobRef mob && mob.target() == player) {
        LoseTarget.drop(mob);
      }
    }
    FieldPort fields = FieldPort.current();
    if (fields.available()) {
      if (fields.open(pet.location(), FieldSpec.builder(AdaptIds.EntityStyles.SMOKE, radius * 0.5D)
          .shape(FieldSpec.Shape.SPHERE, radius * 0.5D).lifetimeTicks(ticks).owner(player).blocksSight()
          .args(StealthFx.shellless(FxArgs.EMPTY)).build()).isPresent()) {
        StealthFx.smokeScreen(this, pet.location().add(0D, 0.6D, 0D), radius * 0.5D, ticks, FxArgs.EMPTY, player);
      }
    }
    cue(pet.location().add(0, 0.8D, 0), new FxCue(TamingDeclarations.CUE_SMOKE_COVER, FxArgs.EMPTY),
        FxPriority.COMBAT, FxKind.FUNCTIONAL, player, (FxEmitter fallback) -> fallback
        .particle(Particles.CAMPFIRE_COSY_SMOKE, 30, 1D, 0.8D, 1D, 0.02D, 0.01D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A pet taking an arrow for you bursts into smoke and hides you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks you stay hidden at levels 1, 2 and 3.", impact = "Higher values hide you longer.")
    int[] cloudTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Radius in which mobs hunting you lose track of you, in blocks.", impact = "Higher values shake off more mobs.")
    double loseRadius = 16D;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 25_000L, 20_000L};
    }
  }
}
