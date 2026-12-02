package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryCartographerPulse;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Discovery leading Agility, first ability: a Cartographer Pulse sent from high above the ground reaches farther and
 * marks more than one structure.
 */
public final class LookoutPulse extends PairAbility<LookoutPulse.Config> {
  private Subscription pulseHook = Subscription.NONE;

  private static final Id LINE_BLOCK = Id.minecraft("yellow_stained_glass");
  private static final Rgb LINE_COLOR = new Rgb(255, 200, 60);

  public LookoutPulse(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("recovery_compass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(rangeMultiplier(level), 2) + "x", 1);
    statLore(v, marks(level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if (PairFinds.pulseClick(e)) {
      pulsed(e.player());
    }
  }

  private void pulsed(PlayerRef player) {
    if (getActiveLevel(player) <= 0 || PairFinds.heightAboveGround(player, getConfig().minimumHeight) < getConfig().minimumHeight) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  protected void onRuntimeActivated() {
    pulseHook = DiscoveryCartographerPulse.PRESSES.after(this, this::pulsed);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    MarkViews.clearViewer(getId().toString(), e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    DiscoveryCartographerPulse pulse = PairAbility.owned(DiscoveryCartographerPulse.ID, DiscoveryCartographerPulse.class);
    int pulseLevel = pulse == null ? 0 : pulse.getActiveLevel(player);
    if (pulseLevel <= 0) {
      return Outcome.MISSED;
    }
    double range = pulse.getSearchRange(pulseLevel) * rangeMultiplier(use.level());
    List<Loc> found = new ArrayList<>();
    int attempts = 0;
    for (String type : getConfig().structureTypes) {
      if (found.size() >= marks(use.level()) || attempts++ >= marks(use.level()) + getConfig().extraSearches) {
        break;
      }
      Loc at = PairFinds.locate(player, Id.parse(type), range);
      if (at != null) {
        found.add(at);
      }
    }
    if (found.isEmpty()) {
      return Outcome.MISSED;
    }
    Loc eye = player.eyeLocation();
    found.sort(Comparator.comparingDouble((Loc at) -> at.distanceSquared(player.location())));
    player.setCompassTarget(found.get(0));
    for (int index = 0; index < found.size(); index++) {
      Vec3 direction = found.get(index).position().subtract(eye.position()).normalize();
      Loc start = eye.add(direction.multiply(0.65D));
      Loc spot = found.get(index);
      boolean beamed = MarkViews.beam(getId().toString(), "beam-" + index, player, new Loc(spot.world(), spot.x(), eye.y(), spot.z()),
          LINE_COLOR, getConfig().lineTicks * 4);
      double horizontal = Math.sqrt((direction.x() * direction.x()) + (direction.z() * direction.z()));
      if (beamed && horizontal > 0.0D) {
        DiscoverySixthSense.pointTowards(this, player, "mark-" + index, direction.x() / horizontal, direction.z() / horizontal,
            Math.sqrt(spot.distanceSquared(eye)), getConfig().lineTicks);
        continue;
      }
      MarkViews.line(getId().toString(), "mark-" + index, player, start,
          start.add(direction.multiply(8D)), AdaptApi.platform().host().items().blockState(LINE_BLOCK), LINE_COLOR,
          0.09D, getConfig().lineTicks);
    }
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    pulseHook.cancel();
    MarkViews.clearChannel(getId().toString());
    super.unregister();
  }

  double rangeMultiplier(int level) {
    return Math.max(1D, byLevel(getConfig().rangeMultiplierByLevel, level));
  }

  int marks(int level) {
    return Math.max(1, byLevel(getConfig().marksByLevel, level));
  }

  @ConfigDescription("A Cartographer Pulse sent from high above the ground reaches farther and marks more than one structure.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks of air below you a pulse needs to count as sent from high up.", impact = "Higher values ask for a higher perch.")
    int minimumHeight = 10;
    @ConfigDoc(value = "Pulse range multiplier at levels 1, 2 and 3.", impact = "Higher values find structures farther away but search longer.")
    double[] rangeMultiplierByLevel = {1.5D, 1.75D, 2D};
    @ConfigDoc(value = "Structures marked at levels 1, 2 and 3, each of a different kind.", impact = "Higher values show more directions at once.")
    int[] marksByLevel = {1, 2, 3};
    @ConfigDoc(value = "Structure kinds searched, in order, until enough are marked.", impact = "Kinds earlier in the list are marked first.")
    String[] structureTypes = {"minecraft:jigsaw", "minecraft:ruined_portal", "minecraft:mineshaft", "minecraft:desert_pyramid",
        "minecraft:jungle_temple", "minecraft:shipwreck"};
    @ConfigDoc(value = "Searches allowed past the number of marks, for kinds that are not in range.", impact = "Higher values find more marks but cost more search work.")
    int extraSearches = 1;
    @ConfigDoc(value = "How long each direction line shows, in ticks.", impact = "Higher values keep the lines up longer.")
    int lineTicks = 80;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 20_000L, 20_000L};
    }
  }
}
