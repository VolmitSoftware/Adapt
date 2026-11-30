package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryStructures;
import art.arcane.adapt.content.adaptation.discovery.StructureSense;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Discovery, second ability: while you Meditate, Sixth Sense lists every structure in reach, each with
 * the way to it.
 */
public final class StillCompass extends MeditationAbility<StillCompass.Config> {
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
        (StructureSense.Sensed found) -> player.sendMessage(line(origin, found)));
    return true;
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
    double[] rangeByLevel = {64D, 96D, 128D};
    @ConfigDoc(value = "Search steps run each second.", impact = "Higher values list faster but do more work.")
    int searchStepsPerSecond = 10;
  }
}
