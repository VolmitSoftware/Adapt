package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

/**
 * Golemancy leading Pickaxe, second ability: when a Breaker golem finishes a break, it runs a Quarry Sense scan from
 * where it stands and the ore it finds glows for you.
 */
public final class GolemSurvey extends PairAbility<GolemSurvey.Config> {
  private final Golems.Cooldowns golems = new Golems.Cooldowns();

  public GolemSurvey(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().glowMillisByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().golemCooldownMillisByLevel, level), 0), 3);
  }

  @Override
  public void unregister() {
    golems.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(GolemTaskDoneEvent e) {
    if (GolemWork.BREAK.equals(e.task().type()) && Golems.runs(e.golem(), GolemCoreType.BREAKER)
        && getActiveLevel(e.owner()) > 0 && golems.ready(e.golem().id(), System.currentTimeMillis())) {
      fire(e.owner(), null, e.at(), false, e.golem());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    WorldRef world = golem == null ? null : golem.entity().world();
    if (world == null) {
      return Outcome.MISSED;
    }
    golems.start(golem.id(), System.currentTimeMillis(), byLevel(getConfig().golemCooldownMillisByLevel, use.level()));
    Loc at = golem.entity().location();
    int r = (int) Math.round(byLevel(getConfig().radiusByLevel, use.level()));
    int ticks = (int) (byLevel(getConfig().glowMillisByLevel, use.level()) / 50L);
    int checked = 0;
    int shown = 0;
    for (int dy = -r / 2; dy <= r / 2 && checked < getConfig().maxChecked && shown < getConfig().maxShown; dy++) {
      for (int dx = -r; dx <= r && checked < getConfig().maxChecked && shown < getConfig().maxShown; dx++) {
        for (int dz = -r; dz <= r && checked < getConfig().maxChecked && shown < getConfig().maxShown; dz++) {
          checked++;
          BlockRef block = world.blockAt(at.blockX() + dx, at.blockY() + dy, at.blockZ() + dz);
          Id type = block.type();
          if (PickaxeVein.isOre(type)
              && PickaxeQuarrySense.showOre(this, use.player(), block.location(), type, PickaxeQuarrySense.oreColor(type), ticks)) {
            shown++;
          }
        }
      }
    }
    return shown > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("When a Breaker golem finishes a break, ore around it glows for you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around the golem the scan reaches at levels 1, 2 and 3; half of it up and down.", impact = "Higher values find ore farther away.")
    double[] radiusByLevel = {6D, 9D, 12D};
    @ConfigDoc(value = "How long found ore glows at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the glow up longer.")
    long[] glowMillisByLevel = {10_000L, 15_000L, 20_000L};
    @ConfigDoc(value = "Time each golem waits between two scans at levels 1, 2 and 3, in milliseconds.", impact = "Lower values scan more often.")
    long[] golemCooldownMillisByLevel = {60_000L, 45_000L, 30_000L};
    @ConfigDoc(value = "Most blocks one scan looks at.", impact = "Higher values cover the whole radius but cost more.")
    int maxChecked = 8_000;
    @ConfigDoc(value = "Most ore blocks one scan shows.", impact = "Higher values show more ore at once.")
    int maxShown = 24;
  }
}
