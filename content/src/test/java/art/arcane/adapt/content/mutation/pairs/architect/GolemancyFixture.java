package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.adaptation.golemancy.InputNodeBehavior;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeContainer;

import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Bound iron golems for the Architect and Golemancy tests: real fake bodies behind mocked handles in a mocked registry. */
final class GolemancyFixture implements AutoCloseable {
  static final Id IRON_GOLEM = Id.minecraft("iron_golem");
  final GolemRegistry registry = mock(GolemRegistry.class);
  private final SignatureBench bench;
  private final List<GolemHandle> golems = new ArrayList<>();
  private final MockedStatic<GolemancyRuntime> runtime;
  private final MockedStatic<InputNodeBehavior> linked;
  private final java.util.Map<UUID, BlockRef> chests = new java.util.HashMap<>();
  private GolemRegistry.BindBlock refuse;

  GolemancyFixture(SignatureBench bench) {
    this.bench = bench;
    bench.world.spawns(IRON_GOLEM, (Loc at) -> base(new RigMob(IRON_GOLEM, at)));
    when(registry.loadedOf(any(UUID.class))).thenAnswer(invocation -> {
      UUID owner = invocation.getArgument(0);
      return golems.stream().filter((GolemHandle h) -> owner.equals(h.owner())).toList();
    });
    when(registry.bindBlock(any(), any(), any(), any())).thenAnswer(invocation -> Optional.ofNullable(refuse));
    when(registry.bind(any(), any(), any(), any())).thenAnswer(invocation -> {
      PlayerRef owner = invocation.getArgument(0);
      return handle(owner.uuid(), (RigMob) invocation.getArgument(1));
    });
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenAnswer(invocation -> {
      EntityRef entity = invocation.getArgument(0);
      return golems.stream().filter((GolemHandle h) -> h.entity() == entity).findFirst();
    });
    linked = mockStatic(InputNodeBehavior.class, CALLS_REAL_METHODS);
    linked.when(() -> InputNodeBehavior.linkedChest(any(GolemHandle.class))).thenAnswer(invocation -> {
      GolemHandle handle = invocation.getArgument(0);
      return chests.get(handle.id());
    });
  }

  /** The next bind refuses with {@code block}, or binds when null. */
  void refuse(GolemRegistry.BindBlock block) {
    refuse = block;
  }

  /** A bound golem of the bench player at ({@code x}, Y, {@code z}). */
  RigMob golem(double x, double z) {
    RigMob mob = bench.world.add(base(new RigMob(IRON_GOLEM, new Loc(bench.world, x, SignatureBench.Y, z))));
    mob.setHealth(100D);
    bench.platform.host().track(mob);
    handle(bench.player.uuid(), mob);
    return mob;
  }

  GolemHandle handleOf(RigMob mob) {
    return golems.stream().filter((GolemHandle h) -> h.entity() == mob).findFirst().orElseThrow();
  }

  /** Puts a new body behind the same handle, as waking a golem from Stasis does. */
  RigMob rewake(RigMob old) {
    GolemHandle handle = handleOf(old);
    old.remove();
    RigMob mob = bench.world.add(base(new RigMob(IRON_GOLEM, old.location())));
    mob.setHealth(100D);
    bench.platform.host().track(mob);
    when(handle.entity()).thenReturn(mob);
    return mob;
  }

  /** Links a chest at ({@code x}, Y, {@code z}) as the golem's Input node chest and returns its inventory. */
  FakeContainer chest(RigMob golem, int x, int z) {
    FakeContainer container = new FakeContainer(27);
    bench.world.set(x, SignatureBench.Y, z, "chest");
    bench.world.blockInventory(new art.arcane.adapt.platform.value.BlockPos(x, SignatureBench.Y, z), container);
    chests.put(handleOf(golem).id(), bench.world.blockAt(x, SignatureBench.Y, z));
    return container;
  }

  private static RigMob base(RigMob mob) {
    mob.setAttributeBase(Attributes.MAX_HEALTH, 100D);
    mob.setAttributeBase(Attributes.ARMOR, 0D);
    mob.setAttributeBase(Attributes.KNOCKBACK_RESISTANCE, 0D);
    return mob;
  }

  private GolemHandle handle(UUID owner, RigMob mob) {
    GolemState state = mock(GolemState.class);
    when(state.owner()).thenReturn(owner);
    when(state.body()).thenReturn(GolemBody.IRON);
    when(state.carried()).thenReturn(List.of());
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.id()).thenReturn(UUID.randomUUID());
    when(handle.entityId()).thenReturn(mob.uuid());
    when(handle.owner()).thenReturn(owner);
    when(handle.entity()).thenReturn(mob);
    when(handle.state()).thenReturn(state);
    when(handle.body()).thenReturn(GolemBody.IRON);
    when(handle.core()).thenReturn(GolemCoreType.BLANK);
    golems.add(handle);
    return handle;
  }

  @Override
  public void close() {
    linked.close();
    runtime.close();
  }
}
