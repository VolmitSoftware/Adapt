package art.arcane.adapt.content.mutation.pairs.stealth;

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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Agility, second ability: Item Snatch works while you sprint at full Wind Up, pulling the drops along
 * your path into your inventory without stopping to sneak. Full Wind Up is read as a sprint held unbroken for as long
 * as Wind Up takes to build.
 */
public final class RunningSnatch extends PairAbility<RunningSnatch.Config> {
  private final Map<UUID, Long> sprintingSince = new ConcurrentHashMap<>();
  private final Map<UUID, Long> nextPulse = new ConcurrentHashMap<>();

  public RunningSnatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().itemsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!player.isSprinting() || player.vehicle() != null) {
      sprintingSince.remove(player.uuid());
      return;
    }
    long now = System.currentTimeMillis();
    long since = sprintingSince.computeIfAbsent(player.uuid(), (UUID id) -> now);
    Long next = nextPulse.get(player.uuid());
    if (now - since < getConfig().windUpMillis || (next != null && now < next) || getActiveLevel(player) <= 0) {
      return;
    }
    nextPulse.put(player.uuid(), now + getConfig().pulseMillis);
    fire(player, null, player.location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    sprintingSince.remove(e.player().uuid());
    nextPulse.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int pulled = 0;
    for (ItemEntityRef drop : StealthKit.drops(player, byLevel(getConfig().reachByLevel, use.level()),
        byLevel(getConfig().itemsByLevel, use.level()), (ItemEntityRef item) -> canSnatchItem(player, item))) {
      UnarmedFx.flyIn(drop.item(), drop.location(), player);
      if (safeGiveItem(player, drop, drop.item().copy())) {
        pulled++;
      }
    }
    if (pulled == 0) {
      return Outcome.MISSED;
    }
    cue(player.location().add(0, 1, 0), new FxCue(StealthDeclarations.cue("running_snatch"), FxArgs.builder()
            .vector("direction", player.movement()).integer("count", pulled).build()), FxPriority.TRAIL,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.ENCHANT, 4, 0.3D));
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    sprintingSince.clear();
    nextPulse.clear();
    super.unregister();
  }

  @ConfigDescription("Item Snatch pulls drops into your inventory while you sprint at full Wind Up.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach in blocks drops are pulled from at levels 1, 2 and 3.", impact = "Higher values grab drops farther from your path.")
    double[] reachByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Most drops pulled on each pulse at levels 1, 2 and 3.", impact = "Higher values clear bigger piles.")
    int[] itemsByLevel = {8, 16, 32};
    @ConfigDoc(value = "How long a sprint must last before Wind Up is full, in milliseconds.", impact = "Lower values let shorter sprints snatch.")
    long windUpMillis = 2_000L;
    @ConfigDoc(value = "Time between two pulls while you sprint, in milliseconds.", impact = "Lower values pull more often but scan more.")
    long pulseMillis = 250L;
  }
}
