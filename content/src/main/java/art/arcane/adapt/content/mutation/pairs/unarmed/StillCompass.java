package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryStructures;
import art.arcane.adapt.content.adaptation.discovery.StructureSense;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Discovery, second ability: while you Meditate, Sixth Sense lists every structure in reach, each with
 * the way to it.
 */
public final class StillCompass extends MeditationAbility<StillCompass.Config> {
  private static final double RING_RADIUS = 2.5D;
  private static final int RING_TICKS = 200;
  private static final Rgb COMPASS_TINT = new Rgb(232, 196, 92);
  private static final String[] HEADINGS = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
  private final StructureSense sense = new StructureSense();
  private final Set<UUID> listed = ConcurrentHashMap.newKeySet();

  public StillCompass(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Override
  public void onTick() {
    for (int step = 0; step < getConfig().searchStepsPerSecond && sense.hasWork(); step++) {
      sense.tick();
    }
    super.onTick();
  }

  @Override
  protected boolean pulse(PlayerRef player, int level) {
    if (!listed.add(player.uuid())) {
      return true;
    }
    Loc origin = player.location();
    sense.begin(player, origin, byLevel(getConfig().rangeByLevel, level), DiscoveryStructures.SENSED,
        (StructureSense.Sensed found) -> {
          if (!bearing(player, origin, found)) {
            player.sendMessage(line(origin, found));
          }
        });
    return true;
  }

  /** A marker on the ring around the player, on the bearing to {@code found}; false where marks are not drawn. */
  private boolean bearing(PlayerRef player, Loc origin, StructureSense.Sensed found) {
    Vec3 flat = new Vec3(found.x() - origin.x(), 0D, found.z() - origin.z());
    if (!MarkPort.current().renders(player) || flat.lengthSquared() < 1.0E-6D) {
      return false;
    }
    Loc center = origin.add(0D, 1D, 0D);
    Loc marker = center.add(flat.normalize().multiply(RING_RADIUS));
    return MarkPort.current().line("unarmed/still_compass", found.name(), player, center, marker,
        MarkStyle.outline(COMPASS_TINT), RING_TICKS);
  }

  @Override
  protected void idle(PlayerRef player) {
    if (listed.remove(player.uuid())) {
      sense.cancel(player.uuid());
    }
  }

  /** One listed structure: its name, the heading to it and how far it is. */
  static String line(Loc from, StructureSense.Sensed found) {
    double dx = found.x() - from.x();
    double dz = found.z() - from.z();
    double yaw = Math.toDegrees(Math.atan2(-dx, dz));
    int heading = (int) Math.floorMod(Math.round(yaw / 45D), 8L);
    return found.symbol() + " " + found.name() + " " + HEADINGS[heading] + " " + Math.round(Math.sqrt((dx * dx) + (dz * dz)));
  }

  @Override
  public void unregister() {
    sense.close();
    super.unregister();
  }

  @ConfigDescription("While you Meditate, Sixth Sense lists every structure in reach with the way to each.")
  public static class Config extends MeditationAbility.Config {
    @ConfigDoc(value = "Blocks around you the listing reaches at levels 1, 2 and 3.", impact = "Higher values list farther structures.")
    double[] rangeByLevel = {96D, 144D, 192D};
    @ConfigDoc(value = "Search steps run each second.", impact = "Higher values list faster but do more work.")
    int searchStepsPerSecond = 10;
  }
}
