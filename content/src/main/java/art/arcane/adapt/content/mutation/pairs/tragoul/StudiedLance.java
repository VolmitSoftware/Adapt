package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryInsight;
import art.arcane.adapt.content.adaptation.discovery.InsightLens;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * TragOul leading Discovery, second ability: a kill fires a Corpse Lance at the creature you last looked over with
 * Insight, when it is within reach of the corpse, before any other.
 */
public final class StudiedLance extends LanceAbility<StudiedLance.Config> {
  private static final MarkStyle RETICLE = MarkStyle.outline(new Rgb(214, 190, 120)).seenThroughWalls();

  private final Map<UUID, Studied> studied = playerState();

  public StudiedLance(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("map"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    Studied last = studied.get(player.uuid());
    if (last != null && now - last.lookedAt() < getConfig().lookIntervalMillis
        || LanceShots.level(player, DiscoveryInsight.ID) <= 0) {
      return;
    }
    LivingRef seen = InsightLens.lookTarget(player, player.eyeLocation(), getConfig().lookRange);
    if (seen != null) {
      studied.put(player.uuid(), new Studied(seen.uuid(), now, now));
      if (last == null || !last.target().equals(seen.uuid())) {
        TragoulCues.markEntity(TragOulDeclarations.MARK_CHANNEL_STUDIED, player.uuid().toString(), player, seen,
            RETICLE, (int) (getConfig().memoryMillis / 50L));
      }
    } else if (last != null) {
      studied.put(player.uuid(), new Studied(last.target(), last.seenAt(), now));
    }
  }

  @Override
  protected @Nullable LivingRef pick(PlayerRef player, int level, LivingRef corpse, Loc from, double range) {
    Studied last = studied.get(player.uuid());
    double reach = byLevel(getConfig().reachByLevel, level);
    if (last != null && System.currentTimeMillis() - last.seenAt() <= getConfig().memoryMillis) {
      EntityRef entity = AdaptApi.platform().host().entity(last.target());
      if (entity instanceof LivingRef living && living.location().sameWorld(from)
          && living.location().distanceSquared(from) <= reach * reach
          && LanceShots.lanceable(this, player, corpse, living)) {
        return living;
      }
    }
    return super.pick(player, level, corpse, from, range);
  }

  private record Studied(UUID target, long seenAt, long lookedAt) {
  }

  @ConfigDescription("Kills fire a lance at the creature you last looked over with Insight, before any other.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from the corpse the studied creature may be at levels 1, 2 and 3.", impact = "Higher values let the lance reach a studied creature further away.")
    double[] reachByLevel = {12D, 16D, 20D};
    @ConfigDoc(value = "Farthest a creature can be looked over from, in blocks.", impact = "Higher values let you study creatures from further away.")
    double lookRange = 24D;
    @ConfigDoc(value = "Time between two looks while you move, in milliseconds.", impact = "Lower values notice a new creature sooner but look more often.")
    long lookIntervalMillis = 500L;
    @ConfigDoc(value = "How long a studied creature stays remembered after you look away, in milliseconds.", impact = "Higher values keep the lance's preference longer.")
    long memoryMillis = 30_000L;

    public Config() {
      cooldownMillisByLevel = chainSpacing();
    }
  }
}
