package art.arcane.adapt.testkit;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.world.CloudPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Cloud port over plain {@code minecraft:area_effect_cloud} entities. The port keeps each cloud's radius, growth,
 * duration and contents; spawned clouds are added to the {@link FakeWorld} with their source as responsible entity.
 */
public final class FakeClouds implements CloudPort, AutoCloseable {
  public static final Id CLOUD = Id.minecraft("area_effect_cloud");

  private final Map<UUID, Cloud> clouds = new ConcurrentHashMap<>();
  private final List<EntityRef> spawned = new CopyOnWriteArrayList<>();

  private FakeClouds() {
  }

  public static FakeClouds install() {
    FakeClouds port = new FakeClouds();
    AdaptPorts.install(CloudPort.class, port);
    return port;
  }

  @Override
  public boolean available() {
    return true;
  }

  @Override
  public double radius(EntityRef cloud) {
    Cloud state = state(cloud);
    return state == null ? 0.0D : state.radius;
  }

  @Override
  public void setRadius(EntityRef cloud, double radius) {
    Cloud state = state(cloud);
    if (state != null) {
      state.radius = Math.max(0.0D, radius);
    }
  }

  @Override
  public void setRadiusPerTick(EntityRef cloud, double perTick) {
    Cloud state = state(cloud);
    if (state != null) {
      state.perTick = perTick;
    }
  }

  /** The radius change per tick last set on the cloud. */
  public double radiusPerTick(EntityRef cloud) {
    Cloud state = state(cloud);
    return state == null ? 0.0D : state.perTick;
  }

  @Override
  public int durationTicks(EntityRef cloud) {
    Cloud state = state(cloud);
    return state == null ? 0 : state.duration;
  }

  @Override
  public void setDurationTicks(EntityRef cloud, int ticks) {
    Cloud state = state(cloud);
    if (state != null) {
      state.duration = Math.max(0, ticks);
    }
  }

  @Override
  public PotionContents contents(EntityRef cloud) {
    Cloud state = state(cloud);
    return state == null ? PotionContents.EMPTY : state.contents;
  }

  @Override
  public EntityRef spawnCloud(Loc at, PotionContents contents, double radius, int durationTicks, EntityRef source) {
    if (!(at.world() instanceof FakeWorld world)) {
      return null;
    }
    FakeEntity cloud = world.add(new FakeEntity(CLOUD, at));
    cloud.setResponsibleEntity(source);
    Cloud state = new Cloud();
    state.contents = contents == null ? PotionContents.EMPTY : contents;
    state.radius = Math.max(0.0D, radius);
    state.duration = Math.max(0, durationTicks);
    state.perTick = durationTicks > 0 ? -state.radius / durationTicks : 0.0D;
    clouds.put(cloud.uuid(), state);
    spawned.add(cloud);
    return cloud;
  }

  /** Clouds made through {@link #spawnCloud}, in order. */
  public List<EntityRef> spawned() {
    return List.copyOf(spawned);
  }

  private Cloud state(EntityRef cloud) {
    if (cloud == null || !CLOUD.equals(cloud.type())) {
      return null;
    }
    return clouds.computeIfAbsent(cloud.uuid(), (UUID id) -> new Cloud());
  }

  @Override
  public void close() {
    AdaptPorts.uninstall(CloudPort.class);
  }

  private static final class Cloud {
    private double radius = 3.0D;
    private double perTick;
    private int duration = 600;
    private PotionContents contents = PotionContents.EMPTY;
  }
}
