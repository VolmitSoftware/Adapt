package art.arcane.adapt.bukkit.brain.server;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import org.bukkit.Server;
import org.bukkit.craftbukkit.entity.CraftLivingEntity;
import org.bukkit.craftbukkit.entity.CraftMob;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ServerBrainTargetsTest {
  private final ServerBrainTargets targets = new ServerBrainTargets();

  @BeforeAll
  static void bootstrap() {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
  }

  @Test
  void brainMobRemembersTheNewTarget() {
    MobFixture axolotl = new MobFixture(true, (EntityTargetEvent event) -> {
    });
    CraftLivingEntity victim = living();

    targets.setTarget(axolotl.craft, victim);

    assertThat(axolotl.brain.getMemory(MemoryModuleType.ATTACK_TARGET)).contains(victim.getHandle());
  }

  @Test
  void clearingTheTargetErasesTheMemory() {
    MobFixture axolotl = new MobFixture(true, (EntityTargetEvent event) -> {
    });
    CraftLivingEntity victim = living();
    targets.setTarget(axolotl.craft, victim);

    targets.setTarget(axolotl.craft, null);

    assertThat(axolotl.brain.getMemory(MemoryModuleType.ATTACK_TARGET)).isEmpty();
  }

  @Test
  void settingABrainTargetPostsOneCustomTargetEvent() {
    MobFixture brute = new MobFixture(true, (EntityTargetEvent event) -> {
    });
    CraftPlayer victim = player();

    targets.setTarget(brute.craft, victim);

    assertThat(brute.events).hasSize(1);
    EntityTargetEvent event = brute.events.getFirst();
    assertThat(event.getEntity()).isSameAs(brute.craft);
    assertThat(event.getTarget()).isSameAs(victim);
    assertThat(event.getReason()).isEqualTo(EntityTargetEvent.TargetReason.CUSTOM);
  }

  @Test
  void protectionPluginCancellingAPlayerTargetLeavesTheBrainAlone() {
    MobFixture warden = new MobFixture(true, (EntityTargetEvent event) -> {
      if (event.getTarget() instanceof Player) {
        event.setCancelled(true);
      }
    });
    LivingEntity own = mock(LivingEntity.class);
    warden.brain.setMemory(MemoryModuleType.ATTACK_TARGET, own);

    targets.setTarget(warden.craft, player());

    assertThat(warden.events).hasSize(1);
    assertThat(warden.brain.getMemory(MemoryModuleType.ATTACK_TARGET)).contains(own);
  }

  @Test
  void targetEventRedirectIsWhatTheBrainRemembers() {
    CraftLivingEntity decoy = living();
    MobFixture piglin = new MobFixture(true, (EntityTargetEvent event) -> event.setTarget(decoy));

    targets.setTarget(piglin.craft, player());

    assertThat(piglin.brain.getMemory(MemoryModuleType.ATTACK_TARGET)).contains(decoy.getHandle());
  }

  @Test
  void unchangedBrainTargetPostsNoEvent() {
    MobFixture hoglin = new MobFixture(true, (EntityTargetEvent event) -> {
    });
    CraftLivingEntity victim = living();
    hoglin.brain.setMemory(MemoryModuleType.ATTACK_TARGET, victim.getHandle());

    targets.setTarget(hoglin.craft, victim);

    assertThat(hoglin.events).isEmpty();
  }

  @Test
  void mobWithoutAttackMemoryOnlyGetsTheFieldTarget() {
    MobFixture zombie = new MobFixture(false, (EntityTargetEvent event) -> {
    });
    CraftLivingEntity victim = living();

    targets.setTarget(zombie.craft, victim);

    assertThat(zombie.field.get()).isSameAs(victim.getHandle());
    assertThat(zombie.brain.checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)).isFalse();
  }

  private static CraftLivingEntity living() {
    CraftLivingEntity craft = mock(CraftLivingEntity.class);
    LivingEntity handle = mock(LivingEntity.class);
    when(craft.getHandle()).thenReturn(handle);
    when(handle.getBukkitEntity()).thenReturn(craft);
    return craft;
  }

  private static CraftPlayer player() {
    CraftPlayer craft = mock(CraftPlayer.class);
    ServerPlayer handle = mock(ServerPlayer.class);
    when(craft.getHandle()).thenReturn(handle);
    when(handle.getBukkitEntity()).thenReturn(craft);
    return craft;
  }

  /**
   * A mob on a server whose plugins see every target event through {@code plugins}. The Bukkit setTarget writes the
   * target field without an event, as CraftBukkit does.
   */
  private static final class MobFixture {
    private final AtomicReference<LivingEntity> field = new AtomicReference<>();
    private final List<EntityTargetEvent> events = new ArrayList<>();
    private final CraftMob craft = mock(CraftMob.class);
    private final Brain<Mob> brain;

    private MobFixture(boolean attackMemory, Consumer<EntityTargetEvent> plugins) {
      Mob handle = mock(Mob.class);
      brain = Brain.<Mob>provider(attackMemory
              ? List.of(MemoryModuleType.ATTACK_TARGET, MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE)
              : List.of(), List.of(), (Mob body) -> List.of())
          .makeBrain(handle, Brain.Packed.EMPTY);
      PluginManager pluginManager = mock(PluginManager.class);
      Server server = mock(Server.class);
      when(craft.getHandle()).thenReturn(handle);
      when(craft.getServer()).thenReturn(server);
      when(server.getPluginManager()).thenReturn(pluginManager);
      doAnswer((InvocationOnMock invocation) -> craft).when(handle).getBukkitEntity();
      doAnswer((InvocationOnMock invocation) -> brain).when(handle).getBrain();
      doAnswer((InvocationOnMock invocation) -> {
        Event event = invocation.getArgument(0);
        if (event instanceof EntityTargetEvent target) {
          events.add(target);
          plugins.accept(target);
        }
        return null;
      }).when(pluginManager).callEvent(any());
      doAnswer((InvocationOnMock invocation) -> {
        CraftLivingEntity target = invocation.getArgument(0);
        field.set(target == null ? null : target.getHandle());
        return null;
      }).when(craft).setTarget(any());
    }
  }
}
