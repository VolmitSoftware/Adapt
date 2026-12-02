package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Set;

/** Golemancy leading Herbalism, third ability: your golems standing on grass or moss draw from the ground and heal. */
public final class MossyFrame extends PairAbility<MossyFrame.Config> {
  private static final Set<Id> GROUND = Set.of(Id.minecraft("grass_block"), Id.minecraft("moss_block"), Id.minecraft("moss_carpet"),
      Id.minecraft("mycelium"), Id.minecraft("podzol"), Id.minecraft("rooted_dirt"));

  public MossyFrame(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("moss_block"));
    setInterval(5000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healByLevel, level), 0), 1);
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
    double heal = byLevel(getConfig().healByLevel, use.level());
    int healed = 0;
    for (GolemHandle golem : Golems.near(use.player(), getConfig().radius, (GolemHandle h) -> h.entity().health() < h.entity().maxHealth())) {
      if (healed >= getConfig().maxGolems) {
        break;
      }
      MobRef body = golem.entity();
      if (rooted(body)) {
        healed++;
        AdaptApi.scheduler().runEntity(body, () -> {
          body.heal(heal);
          cue(body.location().add(0, 0.2D, 0), new FxCue(GolemancyDeclarations.CUE_MOSS_MEND, FxArgs.builder()
                  .number("height", body.height()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, use.player(),
              (FxEmitter fx) -> fx.burst(Particles.HAPPY_VILLAGER, 3, 0.4D));
        });
      }
    }
    return healed > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static boolean rooted(MobRef body) {
    Loc at = body.location();
    if (at.world() == null) {
      return false;
    }
    BlockRef feet = at.world().blockAt(at.blockX(), at.blockY(), at.blockZ());
    BlockRef below = at.world().blockAt(at.blockX(), at.blockY() - 1, at.blockZ());
    return GROUND.contains(feet.type()) || GROUND.contains(below.type());
  }

  @ConfigDescription("Your golems standing on grass or moss slowly heal.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health each rooted golem heals every five seconds at levels 1, 2 and 3.", impact = "Higher values heal rooted golems faster.")
    double[] healByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "Blocks from you within which your golems are checked.", impact = "Higher values reach golems farther away.")
    double radius = 48D;
    @ConfigDoc(value = "Most golems healed in one pulse.", impact = "Higher values heal bigger groups at once.")
    int maxGolems = 16;
  }
}
