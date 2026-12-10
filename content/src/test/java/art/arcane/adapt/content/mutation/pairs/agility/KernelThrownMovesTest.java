package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionListener;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Where kernels run, the client throws the move and the server never sets the velocity, so the pair reads the move from
 * the kernel's act while the server velocity still holds nothing of it.
 */
class KernelThrownMovesTest {
  private static final Kernels KERNELS = new Kernels();
  private static final Vec3 FORWARD = new Vec3(0D, 0D, 0.8D);

  @TempDir
  Path data;

  private SignatureBench bench;

  @AfterEach
  void stop() {
    if (bench != null) {
      bench.close();
    }
    AdaptPorts.uninstall(MotionPort.class);
  }

  @Test
  void slickSlideCarriesAKernelSlideThoughTheServerHoldsNoVelocity() {
    start(List.of(SkillAgility.class, SkillKinetics.class), "kinetics", AbilitySlot.SECOND);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    bench.player.setOnGround(true);

    act(AgilityMotionIds.KERNEL_SLIDE, AgilityMotionIds.CUE_SLIDE);

    assertThat(KERNELS.pushedZ(bench.player)).isPositive();
  }

  @Test
  void slidingDrawHoldsAKernelSlideThoughTheServerHoldsNoVelocity() {
    start(List.of(SkillAgility.class, SkillRanged.class), "ranged", AbilitySlot.SECOND);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    bench.player.setOnGround(true);
    bench.player.setActiveItem(FakeItem.of("bow"));

    act(AgilityMotionIds.KERNEL_SLIDE, AgilityMotionIds.CUE_SLIDE);
    bench.advance(1);

    assertThat(KERNELS.pushedZ(bench.player)).isPositive();
  }

  @Test
  void breachingDashBreaksAlongAKernelDashThoughTheServerHoldsNoVelocity() {
    start(List.of(SkillAgility.class, SkillPickaxes.class), "pickaxe", AbilitySlot.FIRST);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    bench.world.set(0, SignatureBench.Y, 1, "stone");

    act(AgilityMotionIds.KERNEL_AIR_DASH, AgilityMotionIds.CUE_DASH);

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 1).isAir()).isTrue();
  }

  @Test
  void bearingDashBendsAKernelDashThoughTheServerHoldsNoVelocity() {
    start(List.of(SkillAgility.class, SkillDiscovery.class), "discovery", AbilitySlot.FIRST);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    AgilityParents.learn(bench, "discovery", Omniscience.class, 1);
    Box bounds = new Box(1.5D, SignatureBench.Y, 22.5D, 5.5D, SignatureBench.Y + 4D, 26.5D);
    bench.world.structuresAt(new ChunkPos(0, 1),
        List.of(new GeneratedStructure(Id.minecraft("village_plains"), Id.minecraft("jigsaw"), bounds)));

    act(AgilityMotionIds.KERNEL_AIR_DASH, AgilityMotionIds.CUE_DASH);

    assertThat(KERNELS.pushedZ(bench.player)).isPositive();
  }

  @Test
  void springbackRiposteArmsOnAKernelKipThoughTheServerHoldsNoVelocity() {
    start(List.of(SkillAgility.class, SkillSwords.class), "swords", AbilitySlot.THIRD);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
    bench.player.holding(FakeItem.of("iron_sword"));
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    AgilityParents.struck(bench, zombie);

    act(AgilityMotionIds.KERNEL_KIP_UP, AgilityMotionIds.CUE_KIP_UP);

    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isCloseTo(8D, within(1.0E-9D));
  }

  private void start(List<Class<? extends SimpleSkill<?>>> skills, String partner, AbilitySlot slot) {
    AdaptPorts.install(MotionPort.class, KERNELS);
    bench = new SignatureBench(data, skills);
    bench.ability("agility", partner, slot, 1);
    bench.player.setOnGround(false);
    bench.player.setVelocity(Vec3.ZERO);
    bench.player.setMovement(Vec3.ZERO);
  }

  private void act(Id kernel, Id cue) {
    MotionGrant.of(kernel).sync(bench.player, Id.adapt("test/grant"), MotionTuning.ofLevel(1));
    KERNELS.act(kernel, bench.player, cue, FORWARD);
  }

  /** A motion port whose kernels act when a test says so. */
  private static final class Kernels implements MotionPort {
    private final Map<Id, List<MotionListener>> listeners = new ConcurrentHashMap<>();
    private final Map<UUID, MotionTuning> pushes = new ConcurrentHashMap<>();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public Subscription onAct(Id kernel, MotionListener listener) {
      List<MotionListener> heard = listeners.computeIfAbsent(kernel, (Id id) -> new CopyOnWriteArrayList<>());
      heard.add(listener);
      return () -> heard.remove(listener);
    }

    @Override
    public void grant(PlayerRef player, Id kernel, MotionTuning tuning) {
      if (kernel.equals(AgilityMotionIds.KERNEL_PUSH)) {
        pushes.put(player.uuid(), tuning);
      }
    }

    /** The forward speed of the last push an ability sent through the push kernel, 0 when none. */
    double pushedZ(PlayerRef player) {
      MotionTuning push = pushes.remove(player.uuid());
      return push == null ? 0D : push.scalar("z", 0D);
    }

    void act(Id kernel, PlayerRef player, Id cue, Vec3 velocity) {
      MotionResult result = MotionResult.act(MotionState.IDLE, velocity).withCue(new FxCue(cue, FxArgs.builder().build()));
      for (MotionListener listener : listeners.getOrDefault(kernel, List.of())) {
        listener.acted(player, result);
      }
    }
  }
}
