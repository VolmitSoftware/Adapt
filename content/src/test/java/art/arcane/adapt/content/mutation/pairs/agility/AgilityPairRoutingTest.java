package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.BindingPort;
import art.arcane.adapt.api.input.KeyEdge;
import art.arcane.adapt.api.input.KeyListener;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.internal.ClientFeatures;
import art.arcane.adapt.api.motion.MotionListener;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.AgilityDeclarations;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/** The Agility pair abilities on a client that reports its key bindings, and on one that does not. */
class AgilityPairRoutingTest {
  private static final Kernels KERNELS = new Kernels();

  @TempDir
  Path data;

  private SignatureBench bench;
  private final Keys keys = new Keys();
  private final Set<UUID> keyed = ConcurrentHashMap.newKeySet();

  @AfterEach
  void stop() {
    if (bench != null) {
      bench.close();
    }
    AdaptPorts.uninstall(BindingPort.class);
    AdaptPorts.uninstall(ClientFeatures.class);
    AdaptPorts.uninstall(MotionPort.class);
  }

  @Test
  void theWallJumpBindingHangsAKeyedPlayerFromAPitonWithoutAnySneak() {
    pitons(true);
    stuckArrow();
    bench.player.setOnGround(false);
    bench.player.setVelocity(new Vec3(0D, -0.5D, 0D));

    keys.edge(bench.player, AgilityDeclarations.WALL_JUMP, KeyEdge.PRESS);
    bench.advance(1);
    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
    keys.edge(bench.player, AgilityDeclarations.WALL_JUMP, KeyEdge.RELEASE);
    bench.advance(1);

    assertThat(bench.player.velocity().y()).isEqualTo(0.75D);
  }

  @Test
  void aKeyedPlayerWhoReboundTheLatchAwayFromSneakIsNotHungBySneaking() {
    pitons(true);
    stuckArrow();
    bench.player.setOnGround(false);
    bench.player.setVelocity(new Vec3(0D, -0.5D, 0D));

    sneak(true);

    assertThat(bench.player.velocity()).isEqualTo(new Vec3(0D, -0.5D, 0D));
  }

  @Test
  void aKeyedPlayerWhoseLatchStillFollowsSneakHangsBySneakingAndNotTwice() {
    pitons(true);
    keys.following = true;
    FakeProjectile arrow = stuckArrow();
    bench.player.setOnGround(false);
    bench.player.setVelocity(new Vec3(0D, -0.5D, 0D));

    sneak(true);
    keys.edge(bench.player, AgilityDeclarations.WALL_JUMP, KeyEdge.PRESS);
    bench.advance(1);
    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
    sneak(false);
    keys.edge(bench.player, AgilityDeclarations.WALL_JUMP, KeyEdge.RELEASE);
    bench.advance(1);

    assertThat(bench.player.velocity().y()).isEqualTo(0.75D);
    assertThat(arrow.isValid()).isTrue();
  }

  @Test
  void aPlayerWithoutTheModStillHangsBySneaking() {
    pitons(false);
    stuckArrow();
    bench.player.setOnGround(false);
    bench.player.setVelocity(new Vec3(0D, -0.5D, 0D));

    sneak(true);
    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
    sneak(false);

    assertThat(bench.player.velocity().y()).isEqualTo(0.75D);
  }

  @Test
  void whereKernelsRunTheDashActFiresTheDashPairWhateverKeyThrewIt() {
    AdaptPorts.install(MotionPort.class, KERNELS);
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillTragOul.class));
    bench.ability("agility", "tragoul", AbilitySlot.FIRST, 1);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    MotionGrant.of(AgilityMotionIds.KERNEL_SKYRUNNER).sync(bench.player, Id.adapt("test/grant"),
        MotionTuning.ofLevel(1));
    bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    bench.player.setHealth(10D);
    AgilityMob first = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    AgilityMob second = AgilityMob.at(bench, "zombie", 1.5D, 0.5D);
    bench.player.setOnGround(false);

    KERNELS.act(AgilityMotionIds.KERNEL_SKYRUNNER, bench.player, AgilityMotionIds.CUE_DASH);

    assertThat(first.damageTaken() + second.damageTaken()).isEqualTo(2D);
    assertThat(bench.player.health()).isEqualTo(12D);
  }

  private void pitons(boolean modded) {
    AdaptPorts.install(BindingPort.class, keys);
    AdaptPorts.install(ClientFeatures.class, new ClientFeatures() {
      @Override
      public boolean renders(PlayerRef viewer, ClientFeature feature) {
        return feature == ClientFeature.BINDINGS && keyed.contains(viewer.uuid());
      }
    });
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillRanged.class));
    if (modded) {
      keyed.add(bench.player.uuid());
    }
    bench.ability("agility", "ranged", AbilitySlot.FIRST, 1);
  }

  private FakeProjectile stuckArrow() {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        bench.player.location().add(1D, 1D, 0D)));
    arrow.setInBlock(true);
    arrow.setShooter(bench.player);
    return arrow;
  }

  private void sneak(boolean sneaking) {
    bench.player.setSneaking(sneaking);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, sneaking));
  }

  /** A binding port that reports the edges a test presses. */
  private static final class Keys implements BindingPort {
    private final Map<Id, List<KeyListener>> listeners = new ConcurrentHashMap<>();
    private final Set<Id> held = ConcurrentHashMap.newKeySet();
    private volatile boolean following;

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public boolean following(PlayerRef player, Binding binding) {
      return following;
    }

    @Override
    public boolean down(PlayerRef player, Binding binding) {
      return held.contains(binding.id());
    }

    @Override
    public Subscription onKey(Binding binding, KeyListener listener) {
      List<KeyListener> heard = listeners.computeIfAbsent(binding.id(), (Id id) -> new CopyOnWriteArrayList<>());
      heard.add(listener);
      return () -> heard.remove(listener);
    }

    void edge(PlayerRef player, Binding binding, KeyEdge edge) {
      if (edge == KeyEdge.PRESS) {
        held.add(binding.id());
      } else {
        held.remove(binding.id());
      }
      for (KeyListener listener : listeners.getOrDefault(binding.id(), List.of())) {
        listener.key(player, edge);
      }
    }
  }

  /** A motion port whose kernels act when a test says so. */
  private static final class Kernels implements MotionPort {
    private final Map<Id, List<MotionListener>> listeners = new ConcurrentHashMap<>();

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

    void act(Id kernel, PlayerRef player, Id cue) {
      MotionResult result = MotionResult.act(MotionState.IDLE, Vec3.ZERO)
          .withCue(new FxCue(cue, FxArgs.builder().build()));
      for (MotionListener listener : listeners.getOrDefault(kernel, List.of())) {
        listener.acted(player, result);
      }
    }
  }
}
