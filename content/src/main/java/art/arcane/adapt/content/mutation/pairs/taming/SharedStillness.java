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
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedMeditation;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** Taming leading Unarmed, second ability: while you meditate, your pets nearby gain absorption with you. */
public final class SharedStillness extends PairAbility<SharedStillness.Config> {
  private static final Id ABSORPTION = Id.minecraft("absorption");

  public SharedStillness(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("white_wool"));
    requires(UnarmedMeditation.ID);
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isSneaking() && player.absorption() > 0D) {
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!player.isSneaking() || PetEvents.level(UnarmedMeditation.ID, player) <= 0) {
      return Outcome.MISSED;
    }
    double shared = player.absorption() * byLevel(getConfig().shareByLevel, use.level());
    int amplifier = (int) Math.ceil(shared / 4D) - 1;
    List<LivingRef> pets = TamePets.near(player, getConfig().radius);
    if (amplifier < 0 || pets.isEmpty()) {
      return Outcome.MISSED;
    }
    for (LivingRef pet : pets) {
      AdaptApi.scheduler().runEntity(pet, () -> pet.addEffect(EffectInstance.of(ABSORPTION, getConfig().holdTicks, amplifier)
          .withParticles(false)));
    }
    FieldPort fields = FieldPort.current();
    if (fields.available()) {
      fields.open(player.location(), FieldSpec.builder(AdaptIds.EntityStyles.FIELD, getConfig().radius)
          .shape(FieldSpec.Shape.CYLINDER, 0.2D).owner(player).lifetimeTicks(getConfig().holdTicks)
          .args(FxArgs.builder().id("look", TamingDeclarations.CUE_BREATH).build()).build());
    }
    cue(player.location().add(0, 1, 0), new FxCue(TamingDeclarations.CUE_STILLNESS, FxArgs.EMPTY),
        FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.END_ROD, 3, 0.4D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("While you meditate, your nearby pets share your absorption.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your absorption your pets gain at levels 1, 2 and 3.", impact = "Higher values shield pets more.")
    double[] shareByLevel = {0.75D, 1D, 1.25D};
    @ConfigDoc(value = "Radius around you in which pets share it, in blocks.", impact = "Higher values reach farther pets.")
    double radius = 8D;
    @ConfigDoc(value = "Ticks each refresh of the pets' absorption lasts.", impact = "Higher values keep it after you stop.")
    int holdTicks = 60;
  }
}
