package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionListener;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityKernels;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.mutation.pairs.swords.SwordsKit;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Where kernels run, the client throws the move and the server never sets the velocity, so the pair reads the move from
 * the kernel's act while the server velocity still holds nothing of it.
 */
class KernelThrownMovesTest {
  private final Kernels kernels = new Kernels();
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
  void aKernelSlideBashesWithTheShieldWithoutServerMotion() {
    start(List.of(SkillAgility.class, SkillBlocking.class), "blocking", AbilitySlot.THIRD);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    bench.player.setOnGround(true);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);

    act(AgilityMotionIds.KERNEL_SLIDE, AgilityMotionIds.CUE_SLIDE);

    assertThat(zombie.damageTaken()).isCloseTo(4D, within(0.1D));
    assertThat(zombie.velocity().z()).isPositive();
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void aKernelSlideOnlyCutsWhenASwordIsInHand() {
    start(List.of(SkillAgility.class, SkillSwords.class), "swords", AbilitySlot.SECOND);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    bench.player.setOnGround(true);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    act(AgilityMotionIds.KERNEL_SLIDE, AgilityMotionIds.CUE_SLIDE);
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isFalse();

    bench.player.holding(FakeItem.of("iron_sword"));
    act(AgilityMotionIds.KERNEL_SLIDE, AgilityMotionIds.CUE_SLIDE);
    assertThat(zombie.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(40);
  }

  @Test
  void boreDashBreaksAlongAKernelDashThoughTheServerHoldsNoVelocity() {
    start(List.of(SkillAgility.class, SkillPickaxes.class), "pickaxe", AbilitySlot.FIRST);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    bench.world.set(0, SignatureBench.Y, 1, "stone");

    act(AgilityMotionIds.KERNEL_AIR_DASH, AgilityMotionIds.CUE_DASH);

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 1).isAir()).isTrue();
  }

  @Test
  void anAxeCleavesAtMostTwoTargetsOnTheFirstLevelKernelDash() {
    start(List.of(SkillAgility.class, SkillAxes.class), "axes", AbilitySlot.FIRST);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    bench.player.holding(FakeItem.of("iron_axe"));
    List<AgilityMob> crowd = List.of(AgilityMob.at(bench, "zombie", 0.5D, 1.5D),
        AgilityMob.at(bench, "zombie", 1.5D, 0.5D), AgilityMob.at(bench, "zombie", -0.5D, 0.5D));

    act(AgilityMotionIds.KERNEL_SKYRUNNER, AgilityMotionIds.CUE_DASH);

    assertThat(crowd.stream().filter((AgilityMob mob) -> mob.damageTaken() > 0D).count()).isEqualTo(2L);
  }

  @Test
  void springbackRiposteArmsOnAKernelKipThoughTheServerHoldsNoVelocity() {
    start(List.of(SkillAgility.class, SkillSwords.class), "swords", AbilitySlot.THIRD);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
    bench.player.holding(FakeItem.of("iron_sword"));
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    AgilityParents.struck(bench, zombie);

    act(AgilityMotionIds.KERNEL_KIP_UP, AgilityMotionIds.CUE_KIP_UP);

    SwordsRiposteWindow counter = SwordsKit.riposteWindow();
    assertThat(counter).isNotNull();
    double riposte = 1D + counter.getDamageBonus(counter.getActiveLevel(bench.player));
    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isCloseTo(8D * riposte, within(1.0E-9D));
    assertThat(SwordsKit.riposteArmed(bench.player)).isFalse();
  }

  private void start(List<Class<? extends SimpleSkill<?>>> skills, String partner, AbilitySlot slot) {
    AdaptPorts.install(MotionPort.class, kernels);
    bench = new SignatureBench(data, skills);
    bench.ability("agility", partner, slot, 1);
    bench.player.setOnGround(false);
    bench.player.setVelocity(Vec3.ZERO);
    bench.player.setMovement(Vec3.ZERO);
  }

  private void act(Id kernel, Id cue) {
    MotionGrant.of(kernel).sync(bench.player, Id.adapt("test/grant"), MotionTuning.ofLevel(1));
    kernels.act(kernel, bench.player, cue, FORWARD);
  }

  /** A motion port whose kernels act when a test says so. */
  private static final class Kernels implements MotionPort {
    private final Map<Id, List<MotionListener>> listeners = new ConcurrentHashMap<>();
    private MotionState slide = MotionState.IDLE;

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
    public MotionState state(PlayerRef player, Id kernel) {
      return AgilityMotionIds.KERNEL_SLIDE.equals(kernel) ? slide : MotionState.IDLE;
    }

    void act(Id kernel, PlayerRef player, Id cue, Vec3 velocity) {
      if (AgilityMotionIds.KERNEL_SLIDE.equals(kernel)) {
        slide = MotionState.IDLE.enter(AgilityKernels.SLIDING, velocity);
      }
      MotionResult result = MotionResult.act(state(player, kernel), velocity)
          .withCue(new FxCue(cue, FxArgs.builder().build()));
      for (MotionListener listener : listeners.getOrDefault(kernel, List.of())) {
        listener.acted(player, result);
      }
    }
  }
}
