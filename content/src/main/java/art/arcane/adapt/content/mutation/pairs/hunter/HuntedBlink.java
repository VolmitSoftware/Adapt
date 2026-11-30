package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.adaptation.rift.upgraded.PhaseStep;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Rift, second ability: a hit that sets off Blood Frenzy's speed burst also makes Phase Step's blink,
 * which stands in for Rift Blink, ready again, so the burst can end in a blink away.
 */
public final class HuntedBlink extends PairAbility<HuntedBlink.Config> {
  private final Map<UUID, Long> rearmed = playerState();

  public HuntedBlink(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().intervalMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player == null || !HunterKit.reacts(player, BloodFrenzy.ID) || HunterKit.level(player, PhaseStep.ID) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    Long last = rearmed.get(player.uuid());
    if (last == null || now - last >= byLevel(getConfig().intervalMillisByLevel, getActiveLevel(player))) {
      rearmed.put(player.uuid(), now);
      fire(player, null, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PhaseStep phase = PairAbility.owned(PhaseStep.ID, PhaseStep.class);
    return phase != null && phase.rearm(use.player()) ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("A hit that sets off Blood Frenzy makes Phase Step's blink ready again.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Shortest time between two rearms at levels 1, 2 and 3, in milliseconds.", impact = "Lower values rearm the blink more often.")
    long[] intervalMillisByLevel = {12_000L, 9_000L, 6_000L};
  }
}
