package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ExperienceOrbRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Golemancy leading Enchanting, third ability: Gatherer golems pick up experience orbs too and hand the experience to
 * you when you come near.
 */
public final class OrbCollector extends PairAbility<OrbCollector.Config> {
  /** Experience a Gatherer holds, kept on the golem so a restart or reload does not lose it. */
  private static final DataKey<Integer> HELD = DataKey.adapt("golemancy_orb_collector_held", DataCodecs.INT);

  public OrbCollector(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().capacityByLevel, level), 0), 2);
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
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  void pulse(PlayerRef player) {
    if (getActiveLevel(player) > 0) {
      fire(player, null, player.location(), Mutations.farmed(player, null));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    int capacity = byLevel(getConfig().capacityByLevel, use.level());
    double r = byLevel(getConfig().radiusByLevel, use.level());
    double hand = getConfig().handOffRadius;
    int given = 0;
    for (GolemHandle golem : Golems.near(owner, getConfig().reach, (GolemHandle h) -> Golems.runs(h, GolemCoreType.GATHERER))) {
      MobRef body = golem.entity();
      Integer saved = body.data().get(HELD);
      int was = saved == null ? 0 : saved;
      int held = was;
      for (EntityRef near : body.nearbyEntities(r, r, r)) {
        if (held >= capacity) {
          break;
        }
        if (near instanceof ExperienceOrbRef orb && orb.isValid()) {
          int value = orb.experience() * Math.max(1, orb.count());
          if (value <= capacity - held) {
            held += value;
            orb.remove();
          }
        }
      }
      if (held > 0 && body.location().sameWorld(owner.location()) && body.location().distanceSquared(owner.location()) <= hand * hand) {
        owner.giveExp(held);
        given += held;
        held = 0;
        cue(owner.location().add(0, 1, 0), new FxCue(GolemancyDeclarations.CUE_THREAD, FxArgs.builder().entity("from", body.uuid()).id("particle", AdaptParticles.XP_GLINT.type()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, owner, (FxEmitter emitter) -> emitter.burst(Particles.ENCHANT, 6, 0.4D));
      }
      if (held == was) {
        continue;
      }
      if (held > 0) {
        body.data().set(HELD, held);
      } else {
        body.data().remove(HELD);
      }
    }
    return given > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Gatherer golems pick up experience orbs and hand the experience to you when you come near.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around a Gatherer it collects orbs from at levels 1, 2 and 3.", impact = "Higher values collect from farther.")
    double[] radiusByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Most experience one Gatherer holds at levels 1, 2 and 3.", impact = "Higher values store more between hand-offs.")
    int[] capacityByLevel = {100, 250, 500};
    @ConfigDoc(value = "Blocks from a Gatherer at which it hands you what it holds.", impact = "Higher values hand off from farther.")
    double handOffRadius = 4D;
    @ConfigDoc(value = "Blocks from you within which Gatherers collect orbs.", impact = "Higher values reach farther golems.")
    double reach = 96D;
  }
}
