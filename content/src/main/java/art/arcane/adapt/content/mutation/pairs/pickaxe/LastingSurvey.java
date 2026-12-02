package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockScan;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Chronos, third ability: a Quarry Sense scan's ores glow for longer, and walking back to a scanned
 * spot shows them again without a new scan.
 */
public final class LastingSurvey extends PairAbility<LastingSurvey.Config> {
  private static final int MAX_SPOTS = 6;
  private final Map<UUID, List<Survey>> surveys = new ConcurrentHashMap<>();

  private Subscription key = Subscription.NONE;

  public LastingSurvey(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spyglass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(glowTicks(level) * 50L, 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().memoryMillisByLevel, level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    key = BindingRoute.on(this, PickaxesDeclarations.Bindings.QUARRY_SENSE, (PlayerRef player) -> pressed(player));
  }

  @Override
  public void unregister() {
    key.cancel();
    key = Subscription.NONE;
    super.unregister();
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (!BindingRoute.vanilla(player, PickaxesDeclarations.Bindings.QUARRY_SENSE) || getActiveLevel(player) <= 0 || !PickaxeSignals.quarryScan(e)) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  private void pressed(PlayerRef player) {
    if (player.isOnline() && getActiveLevel(player) > 0 && PickaxeSignals.quarryKey(player)) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (!e.changedBlock()) {
      return;
    }
    PlayerRef player = e.player();
    List<Survey> known = surveys.get(player.uuid());
    if (known == null) {
      return;
    }
    long now = System.currentTimeMillis();
    known.removeIf((Survey survey) -> survey.expiresAt() < now);
    double near = getConfig().returnRadius * getConfig().returnRadius;
    Loc to = e.to();
    for (Survey survey : known) {
      if (survey.spot().sameWorld(to) && survey.spot().distanceSquared(to) <= near && now >= survey.quietUntil()) {
        PickaxeSignals.show(this, player, player.world(), survey.ores(), survey.ticks(), PickaxeQuarrySense::oreColor);
        known.set(known.indexOf(survey), survey.shownAt(now + (survey.ticks() * 50L)));
        return;
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    surveys.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    int ticks = glowTicks(level);
    long memory = byLevel(getConfig().memoryMillisByLevel, level);
    Loc spot = player.location();
    PickaxeSignals.reveal(this, player, getConfig().radius, getConfig().maxOres, PickaxeVein::isOre, ticks,
        PickaxeQuarrySense::oreColor, (List<BlockScan.Match> ores) -> remember(player, spot, ores, ticks, memory));
    return Outcome.INSTANT;
  }

  private void remember(PlayerRef player, Loc spot, List<BlockScan.Match> ores, int ticks, long memory) {
    if (ores.isEmpty()) {
      return;
    }
    long now = System.currentTimeMillis();
    List<Survey> known = surveys.computeIfAbsent(player.uuid(), (UUID id) -> new ArrayList<>());
    if (known.size() >= MAX_SPOTS) {
      known.removeFirst();
    }
    known.add(new Survey(spot, List.copyOf(ores), ticks, now + memory, now + (ticks * 50L)));
  }

  int glowTicks(int level) {
    return Math.max(20, getConfig().baseGlowTicks) * byLevel(getConfig().glowFactorByLevel, level);
  }

  record Survey(Loc spot, List<BlockScan.Match> ores, int ticks, long expiresAt, long quietUntil) {
    Survey shownAt(long quiet) {
      return new Survey(spot, ores, ticks, expiresAt, quiet);
    }
  }

  @ConfigDescription("Quarry Sense outlines last longer and come back when you return to a scanned spot.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks an outline lasts before the level factor.", impact = "Higher values keep every outline up longer.")
    int baseGlowTicks = 120;
    @ConfigDoc(value = "How many times the base outline time they last at levels 1, 2 and 3.", impact = "Higher values keep outlines up longer.")
    int[] glowFactorByLevel = {2, 3, 4};
    @ConfigDoc(value = "How long a scanned spot is remembered at levels 1, 2 and 3, in milliseconds.", impact = "Higher values let you come back later.")
    long[] memoryMillisByLevel = {120_000L, 240_000L, 360_000L};
    @ConfigDoc(value = "Blocks around the scanned spot that count as returning to it.", impact = "Higher values show the outlines again from farther away.")
    double returnRadius = 3D;
    @ConfigDoc(value = "Radius of the remembered scan in blocks.", impact = "Higher values find ore farther away but scan more blocks.")
    int radius = 16;
    @ConfigDoc(value = "Most ores remembered per scan.", impact = "Higher values show more outlines.")
    int maxOres = 16;
  }
}
