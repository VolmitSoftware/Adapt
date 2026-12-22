package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Discovery leading Trag'oul, third ability: stepping into a generated structure you have not stood in lately raises a
 * free Skeletal Servant beside you for a while. It needs no bones; it joins your pack while it lasts.
 */
public final class PilgrimsServant extends PairAbility<PilgrimsServant.Config> {
  final Map<UUID, Map<String, Long>> entered = playerState();
  private final StructureEntries entries = new StructureEntries(entered);

  public PilgrimsServant(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_block"));
    setInterval(500);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(lifetimeTicks(level) * 50D, 0), 1);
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
          if (getActiveLevel(player) > 0 && player.isOnGround()
              && entries.entered(player, System.currentTimeMillis(), getConfig().revisitMillis) != null) {
            fire(player, null, player.location(), false);
          }
        });
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    TragoulSkeletalServant servants = PairAbility.owned(TragoulSkeletalServant.ID, TragoulSkeletalServant.class);
    PlayerRef player = use.player();
    if (servants == null || !servants.isEnabled()) {
      return Outcome.MISSED;
    }
    int servantLevel = Math.max(1, servants.getActiveLevel(player));
    MobRef servant = servants.raise(player, player.location(), servantLevel, lifetimeTicks(use.level()));
    if (servant == null) {
      return Outcome.MISSED;
    }
    return Outcome.lasting(servant, lifetimeTicks(use.level()));
  }

  int lifetimeTicks(int level) {
    return Math.max(20, byLevel(getConfig().lifetimeTicksByLevel, level));
  }

  @ConfigDescription("Walking into a structure you have not been in lately raises a free Skeletal Servant beside you for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the servant stays at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the servant longer.")
    int[] lifetimeTicksByLevel = {1200, 1800, 2400};
    @ConfigDoc(value = "How long you must stay out of a structure before walking in counts again, in milliseconds.", impact = "Higher values raise servants at the same place less often.")
    long revisitMillis = 1_200_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{90_000L, 60_000L, 45_000L};
    }
  }
}
