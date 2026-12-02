package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeSunderMarks;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Chronos leading Axes, third ability: an Hourglass Guard save hardens Bark Hide at once, and every enemy close
 * enough to be slowed by the save takes one Sunder stack.
 */
public final class PetrifiedBark extends GuardSave<PetrifiedBark.Config> {
  private static final Id CUE = Id.adapt("chronos/petrified_bark");
  private static final Id SUNDER_CUE = Id.adapt("chronos/petrified_bark_sunder");

  private static final String SLOT = "petrified";
  private final AxeSunderMarks marks = new AxeSunderMarks(this, Id.adapt("chronos-petrified-bark"),
      (LivingRef target) -> cue(target.location().add(0D, 1D, 0D), FxCue.of(SUNDER_CUE), FxPriority.COMBAT,
          FxKind.AESTHETIC, null, (FxEmitter cueFx) -> cueFx.particle(Particles.CRIT, 6, 0D, 0D, 0D, 0.25D, 0.05D)),
      (PlayerRef attacker) -> {
      });

  public PetrifiedBark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_wood"));
    needs(PlatformNeed.attribute(Attributes.MAX_ABSORPTION));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksByLevel, level), 1);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double points = byLevel(getConfig().stacksByLevel, use.level()) * 4D;
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.MAX_ABSORPTION, points,
        AttributeOperation.ADD_VALUE, getConfig().barkTicks);
    player.setAbsorption(Math.max(player.absorption(), points));
    ChronosFidelity.layer(player, ChronosFidelity.BARK_LAYER, (int) Math.round(points), null, getConfig().barkTicks);
    Loc center = player.location();
    double radius = getConfig().radius;
    int left = getConfig().maxTargets;
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (left <= 0) {
        break;
      }
      if (!(entity instanceof LivingRef living) || entity.uuid().equals(player.uuid())
          || ChronosHourglassGuard.isOwnPet(living, player.uuid())
          || living.location().distanceSquared(center) > radius * radius) {
        continue;
      }
      left--;
      AdaptApi.scheduler().runEntity(living, () -> {
        marks.apply(player, living, 1, getConfig().sunderShred, getConfig().sunderToughnessRatio,
            getConfig().sunderTicks);
        ChronosFidelity.layer(living, ChronosFidelity.CRACK_LAYER, 1, ChronosFidelity.CHRONO, getConfig().sunderTicks);
      });
    }
    cue(center.add(0D, 1D, 0D), FxCue.of(CUE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(Id.minecraft("oak_wood"))),
            12, 0.4D, 0.7D, 0.4D, 0.02D, 0D)
        .sound(Sounds.BLOCK_WOOD_PLACE, 0.7F, 0.6F));
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    marks.clear();
    super.unregister();
  }

  @ConfigDescription("An Hourglass Guard save hardens Bark Hide and sunders the enemies around you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bark Hide stacks granted at levels 1, 2 and 3; each stack is two hearts of absorption.", impact = "Higher values leave more absorption after a save.")
    int[] stacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "Ticks the hardened bark lasts.", impact = "Higher values keep the absorption ceiling up longer.")
    int barkTicks = 200;
    @ConfigDoc(value = "Radius in blocks around you in which enemies take a Sunder stack.", impact = "Higher values reach enemies farther away.")
    double radius = 5D;
    @ConfigDoc(value = "Most enemies one save can sunder.", impact = "Higher values reach more enemies but cost more work.")
    int maxTargets = 16;
    @ConfigDoc(value = "Armor points the Sunder stack removes.", impact = "Higher values strip more armor.")
    double sunderShred = 2D;
    @ConfigDoc(value = "Share of the shred also taken from armor toughness.", impact = "Higher values bite harder on armored enemies.")
    double sunderToughnessRatio = 0.5D;
    @ConfigDoc(value = "Ticks the Sunder stack lasts.", impact = "Higher values keep the armor down longer.")
    int sunderTicks = 120;
  }
}
