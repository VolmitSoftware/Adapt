package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Nether leading Herbalism, second ability: a strider you ride eats a warped fungus from your inventory for a burst
 * of speed.
 */
public final class FungusRein extends PairAbility<FungusRein.Config> {
  static final Id WARPED_FUNGUS = Id.minecraft("warped_fungus");
  private static final String SLOT = "fungus-rein";

  public FungusRein(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("warped_fungus_on_a_stick"));
    setInterval(500);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().burstTicksByLevel, level) * 50L, 0), 1);
  }

  @Override
  public void onTick() {
    for (PlayerProfile profile : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = profile.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> ride(player));
      }
    }
  }

  /** Feeds the strider the player rides. A ridden player fires no move events, so this runs on the tick. */
  void ride(PlayerRef player) {
    LivingRef strider = getActiveLevel(player) > 0 ? NetherKit.strider(player) : null;
    if (strider != null && (player.gameMode() == GameMode.CREATIVE || player.inventory().contains(WARPED_FUNGUS, 1))) {
      fire(player, null, strider.location(), false, strider);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef strider = context(LivingRef.class);
    PlayerRef player = use.player();
    if (strider == null || (player.gameMode() != GameMode.CREATIVE && player.inventory().removeItem(WARPED_FUNGUS, 1) <= 0)) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().burstTicksByLevel, use.level());
    AdaptAttributeService.get().applyTimed(strider, getId().toString(), SLOT, Attributes.MOVEMENT_SPEED,
        getConfig().speedBonus, AttributeOperation.ADD_MULTIPLIED_BASE, ticks);
    AxeFidelity.cue(this, strider, NetherDeclarations.Cues.HEAT_TRAIL, FxArgs.EMPTY, FxPriority.TRANSITION,
        FxKind.AESTHETIC, player,
        () -> fx(strider.location().add(0D, 1D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .burst(Particles.HAPPY_VILLAGER, 6, 0.5D)
        .sound(Sounds.ENTITY_STRIDER_HAPPY, 0.8F, 1.2F));
    return Outcome.lasting(strider, ticks);
  }

  @ConfigDescription("Your strider eats a warped fungus from your inventory for a burst of speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the burst lasts, in ticks, at levels 1, 2 and 3.", impact = "Higher values run fast longer.")
    int[] burstTicksByLevel = {160, 240, 360};
    @ConfigDoc(value = "Speed bonus of the burst, as a share of the strider's speed.", impact = "Higher values run faster.")
    double speedBonus = 0.6D;

    public Config() {
      cooldownMillisByLevel = new long[]{18_000L, 15_000L, 12_000L};
    }
  }
}
