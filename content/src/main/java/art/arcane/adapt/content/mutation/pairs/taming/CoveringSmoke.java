package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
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
import art.arcane.adapt.content.adaptation.stealth.StealthVeil;
import art.arcane.adapt.content.adaptation.taming.TameInterceptor.Interception;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;

/**
 * Taming leading Stealth, third ability: when one of your pets takes an arrow for you with Guardian Instinct, it bursts
 * into a Smoke Pellet cloud and you slip from sight inside it.
 */
public final class CoveringSmoke extends InterceptAbility<CoveringSmoke.Config> {
  private static final Id LEATHER = Id.minecraft("leather");
  public CoveringSmoke(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gunpowder"));
    requires(BloodBond.ID, StealthSmokePellet.ID);
  }


  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().cloudTicksByLevel, level) * 50D, 0), 1);
  }

  @Override
  protected Outcome defend(BlockUse use, Interception hit) {
    LivingRef pet = hit.pet();
    PlayerRef player = use.player();
    if (PetEvents.level(StealthSmokePellet.ID, player) <= 0) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().cloudTicksByLevel, use.level());
    StealthVeil.apply(player, ticks, 0);
    double radius = getConfig().loseRadius;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (entity instanceof MobRef mob && mob.target() == player) {
        LoseTarget.drop(mob);
      }
    }
    FieldPort fields = FieldPort.current();
    boolean opened = fields.available() && fields.open(pet.location(), FieldSpec.builder(AdaptIds.EntityStyles.SMOKE, radius * 0.5D)
        .shape(FieldSpec.Shape.SPHERE, radius * 0.5D).lifetimeTicks(ticks).owner(player).blocksSight()
        .args(StealthFx.smokeArgs(FxArgs.EMPTY, ticks)).build()).isPresent();
    if (!opened) {
      StealthFx.smokeScreen(this, pet.location().add(0D, 0.6D, 0D), radius * 0.5D, ticks, FxArgs.EMPTY, player);
    }
    double height = pet.height();
    ParticleSpec fur = Particles.itemCrack(AdaptApi.platform().host().items().create(LEATHER));
    cue(pet, new FxCue(TamingDeclarations.CUE_SMOKE_COVER,
            FxArgs.builder().id("species", pet.type()).number("height", height).build()),
        FxPriority.COMBAT, FxKind.FUNCTIONAL, player, (FxEmitter fallback) -> fallback
            .particle(Particles.LARGE_SMOKE, 3, 0D, 0.8D, 0D, 0.24D, 0.007D)
            .particle(fur, 3, 0D, height * 0.8D, 0D, 0.2D, 0.05D));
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
