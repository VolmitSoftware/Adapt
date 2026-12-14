package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.SchedulerForwarding;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.fx.SoundCategory;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.util.common.scheduling.Tasks;
import art.arcane.adapt.util.config.TomlCodec;
import org.mockito.MockedStatic;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.function.Consumer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * A fake world for the statue: a clock the test advances, a region scheduler run in tick order, display parts that
 * record every pose sent with its tick and easing, and an owner whose sounds are heard with the tick they arrive on.
 */
final class StatueStage {
  static final double VISIBLE = 0.05D;

  final List<DisplayRef> displays = new ArrayList<>();
  final Map<DisplayRef, List<Pose>> poses = new HashMap<>();
  final List<Heard> heard = new ArrayList<>();
  final WorldRef world;
  final PlayerRef player;
  final MobRef golem;
  final Skill<?> owner;
  private final Map<DisplayRef, Integer> easing = new HashMap<>();
  private final Map<DisplayRef, Transform> standing = new HashMap<>();
  private final PriorityQueue<Timed> queue = new PriorityQueue<>();
  private long millis;
  private int now;
  private int order;

  StatueStage() {
    AdaptCore core = TestCores.install();
    ItemOps ops = mock(ItemOps.class);
    when(ops.blockState(any(Id.class))).thenAnswer(call -> mock(BlockStateRef.class));
    when(core.getPlatform().host().items()).thenReturn(ops);
    TestCores.setField(core, "systemClock", new AdaptClock() {
      @Override
      public long millis() {
        return millis;
      }

      @Override
      public long tick() {
        return now;
      }
    });
    world = mock(WorldRef.class);
    when(world.uid()).thenReturn(UUID.randomUUID());
    when(world.isLoaded()).thenReturn(true);
    player = mock(PlayerRef.class);
    when(player.uuid()).thenReturn(UUID.randomUUID());
    when(player.location()).thenReturn(new Loc(world, 0.5D, 64D, 4.5D, 0F, 0F));
    when(player.eyeLocation()).thenReturn(new Loc(world, 0.5D, 65.6D, 4.5D, 0F, 0F));
    when(player.world()).thenReturn(world);
    when(player.isOnline()).thenReturn(true);
    when(player.isValid()).thenReturn(true);
    doAnswer(call -> {
      heard.add(new Heard(now, call.getArgument(1), call.getArgument(4)));
      return null;
    }).when(player).playSound(any(), any(Id.class), any(SoundCategory.class), anyFloat(), anyFloat());
    when(world.players()).thenReturn(List.of(player));
    when(world.spawnBlockDisplay(any(Loc.class), any(BlockStateRef.class), any())).thenAnswer(call ->
        spawned(mock(BlockDisplayRef.class), call.<Consumer<BlockDisplayRef>>getArgument(2)));
    when(world.spawnItemDisplay(any(Loc.class), any(ItemRef.class), any())).thenAnswer(call ->
        spawned(mock(ItemDisplayRef.class), call.<Consumer<ItemDisplayRef>>getArgument(2)));
    golem = mock(MobRef.class);
    lenient().when(golem.uuid()).thenReturn(UUID.randomUUID());
    lenient().when(golem.isValid()).thenReturn(true);
    lenient().when(golem.world()).thenReturn(world);
    lenient().when(golem.location()).thenReturn(new Loc(world, 0.5D, 64D, 0.5D, 0F, 0F));
    lenient().when(golem.isAware()).thenReturn(true);
    owner = mock(Skill.class);
    when(owner.getId()).thenReturn(Id.adapt("golemancy"));
    when(owner.getColor()).thenReturn(Rgb.of(0x7FE8D8));
    when(owner.areParticlesEnabled()).thenReturn(true);
    when(owner.areSoundsEnabled()).thenReturn(true);
  }

  void close() {
    DisplayRig.closeAll();
    TestCores.clear();
  }

  int now() {
    return now;
  }

  /** Runs {@code body} with the scheduler and the server's effects config {@code toml} in place. */
  void run(String toml, Runnable body) {
    AdaptConfig config;
    try {
      config = TomlCodec.fromToml(toml, AdaptConfig.class);
    } catch (IOException failure) {
      throw new UncheckedIOException(failure);
    }
    try (MockedStatic<AdaptConfig> configuration = mockStatic(AdaptConfig.class);
         MockedStatic<Tasks> scheduling = SchedulerForwarding.mockTasks();
         MockedStatic<Fx> fx = mockStatic(Fx.class, CALLS_REAL_METHODS)) {
      configuration.when(AdaptConfig::get).thenReturn(config);
      fx.when(() -> Fx.now(any(ContentComponent.class), any(Loc.class), any(FxPriority.class), any(FxKind.class), any()))
          .thenAnswer(call -> emitter());
      scheduling.when(() -> Tasks.isOwnedByCurrentRegion(any(Loc.class))).thenReturn(true);
      scheduling.when(() -> Tasks.isOwnedByCurrentRegion(any(EntityRef.class))).thenReturn(true);
      scheduling.when(() -> Tasks.runEntity(any(EntityRef.class), any(Runnable.class))).thenAnswer(call -> {
        call.<Runnable>getArgument(1).run();
        return true;
      });
      scheduling.when(() -> Tasks.runAt(any(Loc.class), any(Runnable.class))).thenAnswer(call -> {
        queue.add(new Timed(now + 1, order++, call.getArgument(1)));
        return true;
      });
      scheduling.when(() -> Tasks.runAt(any(Loc.class), any(Runnable.class), anyInt())).thenAnswer(call -> {
        queue.add(new Timed(now + Math.max(1, call.<Integer>getArgument(2)), order++, call.getArgument(1)));
        return true;
      });
      body.run();
    }
  }

  /** An emitter that hears the sounds sent through it on the tick they are sent, as every player near the statue would. */
  private FxEmitter emitter() {
    FxEmitter emitter = mock(FxEmitter.class, RETURNS_SELF);
    doAnswer(call -> {
      heard.add(new Heard(now, call.getArgument(0), call.getArgument(2)));
      return emitter;
    }).when(emitter).sound(any(Id.class), anyFloat(), anyFloat());
    return emitter;
  }

  void runUntil(int tick) {
    while (!queue.isEmpty() && queue.peek().at() <= tick) {
      Timed next = queue.poll();
      millis += (next.at() - now) * 50L;
      now = next.at();
      next.task().run();
    }
    millis += Math.max(0, tick - now) * 50L;
    now = Math.max(now, tick);
  }

  /** The pose {@code part} stands at once every pose sent up to {@code tick} has arrived. */
  Transform standsAt(DisplayRef part, int tick) {
    Transform last = null;
    for (Pose pose : poses.getOrDefault(part, List.of())) {
      if (pose.tick() <= tick) {
        last = pose.pose();
      }
    }
    return last;
  }

  /** The first tick a part shows at real size, or -1. */
  int firstShown(DisplayRef part) {
    for (Pose pose : poses.getOrDefault(part, List.of())) {
      if (visible(pose.pose())) {
        return pose.tick();
      }
    }
    return -1;
  }

  /** Whether any part shows at {@code tick}, counting a part still easing out of a shown pose as shown. */
  boolean anyShownAt(int tick) {
    for (DisplayRef part : displays) {
      Transform before = null;
      for (Pose pose : poses.getOrDefault(part, List.of())) {
        if (pose.tick() > tick) {
          break;
        }
        boolean easing = tick < pose.tick() + pose.ease();
        if (visible(pose.pose()) || (easing && before != null && visible(before))) {
          if (pose == lastBy(part, tick)) {
            return true;
          }
        }
        before = pose.pose();
      }
    }
    return false;
  }

  private Pose lastBy(DisplayRef part, int tick) {
    Pose last = null;
    for (Pose pose : poses.getOrDefault(part, List.of())) {
      if (pose.tick() <= tick) {
        last = pose;
      }
    }
    return last;
  }

  List<Heard> heard(Id sound) {
    return heard.stream().filter((Heard sent) -> sent.sound().equals(sound)).toList();
  }

  static boolean visible(Transform pose) {
    Vec3 scale = pose.scale();
    return Math.max(scale.x(), Math.max(scale.y(), scale.z())) > VISIBLE;
  }

  private <T extends DisplayRef> T spawned(T display, Consumer<T> prepare) {
    when(display.isValid()).thenReturn(true);
    when(display.data()).thenReturn(mock(DataHolder.class));
    when(display.transform()).thenAnswer(call -> standing.get(display));
    doAnswer(call -> {
      when(display.isValid()).thenReturn(false);
      return null;
    }).when(display).remove();
    doAnswer(call -> {
      easing.put(display, call.getArgument(0));
      return null;
    }).when(display).setInterpolationDuration(anyInt());
    doAnswer(call -> {
      Transform pose = call.getArgument(0);
      standing.put(display, pose);
      poses.computeIfAbsent(display, (DisplayRef key) -> new ArrayList<>())
          .add(new Pose(now, easing.getOrDefault(display, 0), pose));
      return null;
    }).when(display).setTransform(any(Transform.class));
    prepare.accept(display);
    displays.add(display);
    return display;
  }

  record Pose(int tick, int ease, Transform pose) {
  }

  record Heard(int tick, Id sound, float pitch) {
  }

  private record Timed(int at, int order, Runnable task) implements Comparable<Timed> {
    @Override
    public int compareTo(Timed other) {
      return at != other.at ? Integer.compare(at, other.at) : Integer.compare(order, other.order);
    }
  }
}
