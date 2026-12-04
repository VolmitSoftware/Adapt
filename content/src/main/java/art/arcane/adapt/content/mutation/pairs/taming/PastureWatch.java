package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Taming leading Herbalism, first ability: each of your sitting pets runs a small Wildgrowth pulse of its own, and no
 * pet of yours tramples farmland.
 */
public final class PastureWatch extends PairAbility<PastureWatch.Config> {
  private static final int BURST_TICKS = 20;
  private static final Id FARMLAND = Id.minecraft("farmland");

  public PastureWatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat"));
    requires(Wildgrowth.ID);
    setInterval(5000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().petsByLevel, level), 2);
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
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false));
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityChangeBlockEvent e) {
    if (!FARMLAND.equals(e.block().type())) {
      return;
    }
    PlayerRef owner = PetEvents.owner(e.entity());
    if (owner != null && getActiveLevel(owner) > 0) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int strength = strength(player, use.level());
    if (strength <= 0) {
      return Outcome.MISSED;
    }
    int radius = (int) byLevel(getConfig().radiusByLevel, use.level());
    int left = byLevel(getConfig().petsByLevel, use.level());
    int grown = 0;
    for (LivingRef pet : TamePets.near(player, getConfig().petRadius)) {
      if (left <= 0) {
        break;
      }
      if (AdaptApi.platform().host().animals().isSitting(pet)) {
        left--;
        grown += pulse(player, pet.location(), radius, strength);
      }
    }
    return grown > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private int pulse(PlayerRef player, Loc center, int radius, int strength) {
    ThreadLocalRandom random = ThreadLocalRandom.current();
    int grown = 0;
    for (int sample = 0; sample < getConfig().samplesPerPet; sample++) {
      BlockRef block = center.world().blockAt(center.blockX() + random.nextInt(-radius, radius + 1),
          center.blockY() + random.nextInt(-1, 2), center.blockZ() + random.nextInt(-radius, radius + 1));
      BlockStateRef state = block.state();
      if (!HerbalismGrowables.isCrop(block.type()) || state.maxAge() <= 0 || state.age() >= state.maxAge()
          || AdaptApi.settings().isGrowthBlacklisted(block.type()) || !HerbalismGrowthPulses.mayGrow(this, player, block)) {
        continue;
      }
      if (!TimePort.current().accelerate(block, 1D + strength, BURST_TICKS)) {
        block.setState(state.with("age", String.valueOf(Math.min(state.maxAge(), state.age() + strength))), true);
      }
      XpProvenance.recordBonemeal(block);
      grown++;
    }
    if (grown > 0) {
      GuardFx.cue(this, center, TamingDeclarations.CUE_GROWTH, GuardFx.args("radius", radius), FxPriority.AMBIENT, player,
          (FxEmitter emitter) -> {
          });
      cue(center.add(0, 0.5D, 0), new FxCue(TamingDeclarations.CUE_PASTURE_BLOOM,
              FxArgs.builder().number("radius", radius).build()),
          FxPriority.AMBIENT, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback.burst(Particles.COMPOSTER, 4, 0.6D));
    }
    return grown;
  }

  /** Growth steps a pulse gives: your Wildgrowth level less the ability's penalty; 0 without Wildgrowth. */
  private int strength(PlayerRef player, int level) {
    Wildgrowth wildgrowth = PairAbility.owned(Wildgrowth.ID, Wildgrowth.class);
    int wild = wildgrowth == null || !wildgrowth.isEnabled() ? 0 : wildgrowth.getActiveLevel(player);
    return wild <= 0 ? 0 : Math.max(1, wild - byLevel(getConfig().penaltyByLevel, level));
  }

  @ConfigDescription("Sitting pets grow the crops around them, and pets never trample farmland.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of each pet's pulse at levels 1, 2 and 3, in blocks.", impact = "Higher values grow wider fields.")
    double[] radiusByLevel = {3D, 4D, 6D};
    @ConfigDoc(value = "Most sitting pets that pulse at levels 1, 2 and 3.", impact = "Higher values tend more fields.")
    int[] petsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Wildgrowth levels taken off the pulse's strength at levels 1, 2 and 3; never below one step.", impact = "Lower values grow faster.")
    int[] penaltyByLevel = {2, 1, 0};
    @ConfigDoc(value = "Blocks sampled around each pet per pulse.", impact = "Higher values grow more per pulse.")
    int samplesPerPet = 6;
    @ConfigDoc(value = "Radius around you in which sitting pets are found, in blocks.", impact = "Higher values tend farther fields.")
    double petRadius = 64D;
  }
}
