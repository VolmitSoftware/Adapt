package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectFoundation;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.UUID;

/**
 * Discovery leading Architect, third ability: finding a new biome or structure refills Magic Foundation's block
 * budget and clears its cooldown, so you can bridge out over what you just found. Magic Foundation runs at the level
 * Skyhook lends it in a mutated Architect line.
 */
public final class OverlookPlatform extends PairAbility<OverlookPlatform.Config> {
  private final FirstSight firsts = new FirstSight("overlook-platform");

  public OverlookPlatform(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ladder"));
    requires(ArchitectFoundation.ID);
    setInterval(500);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(refill(level), 0), 1);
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
    ArchitectFoundation foundation = PairAbility.owned(ArchitectFoundation.ID, ArchitectFoundation.class);
    PlayerRef player = use.player();
    int foundationLevel = foundation == null ? 0
        : Mutations.level(foundation, (Adaptation<?> adaptation) -> adaptation.getActiveLevel(player));
    if (foundationLevel <= 0) {
      return Outcome.MISSED;
    }
    UUID id = player.uuid();
    if (foundation.cooldowns.remove(id) != null) {
      HudStatus.clear(id, foundation, HudGlyph.COOLDOWN);
    }
    Integer power = foundation.blockPower.get(id);
    if (power != null) {
      int full = foundation.getBlockPower(foundation.getLevelPercent(foundationLevel));
      int refilled = Math.max(power, (int) Math.round(full * refill(use.level())));
      foundation.blockPower.put(id, refilled);
      HudStatus.charges(id, foundation, refilled, full);
    }
    cue(player, new FxCue(DiscoveryDeclarations.CUE_OVERLOOK,
        FxArgs.builder().vector("direction", player.location().direction()).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, fx -> fx
            .particle(Particles.dust(new Rgb(198, 241, 248), 0.55F), 2, 0, 0.15, 0, 0.24, 0)
            .sound(Sounds.BLOCK_STONE_PLACE, 0.25F, 1.6F));
    return Outcome.INSTANT;
  }

  double refill(int level) {
    return Math.max(0D, Math.min(1D, byLevel(getConfig().refillByLevel, level)));
  }

  @ConfigDescription("Finding a new biome or structure refills Magic Foundation's budget and clears its cooldown.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the block budget refilled at levels 1, 2 and 3.", impact = "Higher values refill more blocks.")
    double[] refillByLevel = {0.5D, 0.75D, 1D};

    public Config() {
      cooldownMillisByLevel = new long[]{120_000L, 90_000L, 60_000L};
    }
  }
}
