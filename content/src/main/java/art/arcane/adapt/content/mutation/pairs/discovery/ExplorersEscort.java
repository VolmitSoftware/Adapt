package art.arcane.adapt.content.mutation.pairs.discovery;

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
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Discovery leading Golemancy, second ability: your following golems share Trailblazer's reward. On a first visit to
 * a biome or structure they are healed and get a burst of speed.
 */
public final class ExplorersEscort extends PairAbility<ExplorersEscort.Config> {
  private final FirstSight firsts = new FirstSight("explorers-escort");

  public ExplorersEscort(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("poppy"));
    setInterval(500);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(heal(level) / 2D, 0), 1);
    statLore(v, Format.duration(speedTicks(level) * 50D, 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> {
          if (getActiveLevel(player) > 0 && firsts.check(data, player) != null) {
            fire(player, null, player.location(), false);
          }
        });
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int escorted = 0;
    for (GolemHandle golem : PairGolems.near(player, getConfig().escortRange, getConfig().maxGolems,
        (GolemHandle handle) -> handle.state().mode() == GolemMode.FOLLOW)) {
      MobRef body = golem.entity();
      if (body == null) {
        continue;
      }
      body.heal(heal(use.level()));
      AdaptAttributeService.get().applyTimed(body, getId().toString(), "speed", Attributes.MOVEMENT_SPEED,
          getConfig().speedBonus, AttributeOperation.ADD_MULTIPLIED_TOTAL, speedTicks(use.level()));
      cue(body.location().add(0D, 1D, 0D), new FxCue(GolemancyDeclarations.CUE_BIND, FxArgs.builder().entity("from", player.uuid()).integer("ticks", speedTicks(use.level())).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter.burst(Particles.HAPPY_VILLAGER, 6, 0.5D));
      escorted++;
    }
    return escorted > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  double heal(int level) {
    return Math.max(0D, byLevel(getConfig().healByLevel, level));
  }

  int speedTicks(int level) {
    return Math.max(0, byLevel(getConfig().speedTicksByLevel, level));
  }

  @ConfigDescription("Your following golems are healed and sped up when you find a new biome or structure.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health restored to each following golem at levels 1, 2 and 3.", impact = "Higher values heal golems more.")
    double[] healByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Speed length at levels 1, 2 and 3, in ticks.", impact = "Higher values keep golems fast longer.")
    int[] speedTicksByLevel = {200, 300, 400};
    @ConfigDoc(value = "Movement speed added to each golem, as a share.", impact = "Higher values make golems faster.")
    double speedBonus = 0.4D;
    @ConfigDoc(value = "How far from you a following golem shares the reward, in blocks.", impact = "Higher values reach golems farther behind.")
    double escortRange = 32D;
    @ConfigDoc(value = "Most golems that share the reward.", impact = "Lower values bound the work per visit.")
    int maxGolems = 8;
  }
}
