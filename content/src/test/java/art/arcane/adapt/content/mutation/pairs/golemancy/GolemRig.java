package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemWorkStatus;
import art.arcane.adapt.content.golem.GolemTaskBoards;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.node.NodeIndex;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.content.golem.node.NodeService;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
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

/** Bound golems for the Golemancy ability tests: real fake bodies behind mocked handles in a mocked registry. */
final class GolemRig implements AutoCloseable {
  final GolemBrain brain = mock(GolemBrain.class);
  final GolemRegistry registry = mock(GolemRegistry.class);
  private final SignatureBench bench;
  private final List<GolemHandle> golems = new ArrayList<>();
  private final MockedStatic<GolemancyRuntime> runtime;

  GolemRig(SignatureBench bench) {
    this.bench = bench;
    when(registry.loadedOf(any(UUID.class))).thenAnswer(invocation -> {
      UUID owner = invocation.getArgument(0);
      return golems.stream().filter((GolemHandle h) -> owner.equals(h.owner())).toList();
    });
    when(registry.loaded()).thenAnswer(invocation -> List.copyOf(golems));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(() -> GolemancyRuntime.brain(any(EntityRef.class))).thenReturn(Optional.of(brain));
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenAnswer(invocation -> {
      EntityRef entity = invocation.getArgument(0);
      return golems.stream().filter((GolemHandle h) -> h.entity() == entity).findFirst();
    });
  }

  /** An awake golem of the bench player at ({@code x}, Y, {@code z}) with 100 health, working {@code core}. */
  Golem golem(GolemBody body, GolemCoreType core, double x, double z) {
    return golem(bench.player, body, core, x, z);
  }

  Golem golem(PlayerRef owner, GolemBody body, GolemCoreType core, double x, double z) {
    GolemMob mob = bench.world.add(new GolemMob(body.entityType(), new Loc(bench.world, x, SignatureBench.Y, z)));
    mob.setAttributeBase(Attributes.MAX_HEALTH, 100D);
    mob.setAttributeBase(Attributes.ATTACK_DAMAGE, 10D);
    mob.setHealth(100D);
    bench.platform.host().track(mob);
    GolemState state = mock(GolemState.class);
    when(state.cores()).thenReturn(List.of(core));
    when(state.body()).thenReturn(body);
    when(state.mode()).thenReturn(GolemMode.defaultFor(core));
    when(state.owner()).thenReturn(owner.uuid());
    GolemHandle handle = mock(GolemHandle.class);
    UUID id = UUID.randomUUID();
    when(handle.id()).thenReturn(id);
    when(handle.entityId()).thenReturn(mob.uuid());
    when(handle.owner()).thenReturn(owner.uuid());
    when(handle.entity()).thenReturn(mob);
    when(handle.state()).thenReturn(state);
    when(handle.body()).thenReturn(body);
    when(handle.core()).thenReturn(core);
    when(handle.workStatus()).thenReturn(GolemWorkStatus.WORKING);
    golems.add(handle);
    return new Golem(mob, handle, state);
  }

  /** Marks the golem as a mob that never pays a kill reward, as a live bound golem is (a minion). */
  void noKillReward(Golem golem) {
    MobOrigin.record(golem.mob(), CreatureSpawnEvent.Reason.SPAWNER);
  }

  /** Drops the golem from the registry, as the registry's own death handler does at HIGHEST. */
  void retire(Golem golem) {
    golems.remove(golem.handle());
  }

  /** Sets the ordinary adaptation or upgrade of {@code type} in {@code skill} to {@code level}, as if learned. */
  <A extends Adaptation<?>> A learn(String skill, Class<A> type, int level) {
    Skill<?> line = bench.registry.getSkill(skill);
    List<Adaptation<?>> all = new ArrayList<>(line.getAdaptations());
    all.addAll(SkillHost.of(line).getUpgrades());
    A adaptation = all.stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    bench.profile.getData().getSkillLine(skill).setAdaptation(adaptation, level);
    return adaptation;
  }

  /** Real task boards that the golem runtime hands out, every node unknown to them. */
  GolemTaskBoards boards() {
    GolemTaskBoards boards = new GolemTaskBoards((NodeKey key) -> Optional.empty());
    runtime.when(GolemancyRuntime::boards).thenReturn(Optional.of(boards));
    return boards;
  }

  /** Makes {@code index} the node index the golem runtime hands out. */
  void nodes(NodeIndex index) {
    NodeService service = mock(NodeService.class);
    when(service.index()).thenReturn(index);
    runtime.when(GolemancyRuntime::nodes).thenReturn(Optional.of(service));
  }

  /** Gives the golem a home chest at ({@code x}, Y, {@code z}) and returns its inventory. */
  FakeContainer homeChest(Golem golem, int x, int z) {
    FakeContainer chest = new FakeContainer(27);
    BlockPos pos = new BlockPos(x, SignatureBench.Y, z);
    bench.world.set(x, SignatureBench.Y, z, "chest");
    bench.world.blockInventory(pos, chest);
    when(golem.state().homeChest()).thenReturn(GolemAnchor.of(bench.world.uid(), x, SignatureBench.Y, z));
    return chest;
  }

  /** Posts a melee hit of {@code amount} from {@code damager} on {@code victim} and runs what it scheduled. */
  EntityDamageByEntityEvent hit(EntityRef victim, EntityRef damager, double amount) {
    EntityDamageByEntityEvent e = strike(victim, damager, amount);
    bench.advance(2);
    return e;
  }

  /** Posts a melee hit of {@code amount} from {@code damager} on {@code victim}; what it scheduled still waits. */
  EntityDamageByEntityEvent strike(EntityRef victim, EntityRef damager, double amount) {
    return bench.adapt.post(new EntityDamageByEntityEvent(victim, damager, damager, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), amount, false, FinalDamage.IDENTITY));
  }

  /** A projectile of {@code type} shot by {@code shooter} hitting {@code victim} for {@code amount}. */
  EntityDamageByEntityEvent shot(EntityRef victim, EntityRef shooter, String type, double amount) {
    EntityDamageByEntityEvent e = landed(victim, projectile(shooter, type), amount);
    bench.advance(2);
    return e;
  }

  /** A projectile of {@code type} in flight from {@code shooter}. */
  FakeProjectile projectile(EntityRef shooter, String type) {
    FakeProjectile projectile = bench.world.add(new FakeProjectile(Id.minecraft(type), shooter.location()));
    projectile.setShooter(shooter);
    projectile.setVelocity(new Vec3(1D, 0D, 0D));
    return projectile;
  }

  /** Posts {@code projectile} hitting {@code victim} for {@code amount}; what it scheduled still waits. */
  EntityDamageByEntityEvent landed(EntityRef victim, FakeProjectile projectile, double amount) {
    return bench.adapt.post(new EntityDamageByEntityEvent(victim, projectile, projectile.shooter(),
        DamageCause.PROJECTILE, projectile.type(), amount, false, FinalDamage.IDENTITY));
  }

  /**
   * The knockback the server gives a mob a melee hit landed on, straight after the damage event: half its velocity,
   * pushed 0.4 away from the attacker and 0.4 up, rising no faster than 0.4.
   */
  static void knockBack(FakeLiving victim, EntityRef attacker) {
    Vec3 velocity = victim.velocity();
    Vec3 away = victim.location().position().subtract(attacker.location().position()).withY(0D);
    Vec3 push = away.lengthSquared() < 1.0E-6D ? Vec3.ZERO : away.normalize().multiply(0.4D);
    victim.setVelocity(new Vec3((velocity.x() / 2D) + push.x(), Math.min(0.4D, (velocity.y() / 2D) + 0.4D),
        (velocity.z() / 2D) + push.z()));
  }

  @Override
  public void close() {
    runtime.close();
  }

  record Golem(GolemMob mob, GolemHandle handle, GolemState state) {
    Golem mode(GolemMode mode) {
      when(state.mode()).thenReturn(mode);
      return this;
    }

    Golem dormant() {
      when(handle.isDormant()).thenReturn(true);
      return this;
    }
  }
}
