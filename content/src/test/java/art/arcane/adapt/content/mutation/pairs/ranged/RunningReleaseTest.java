package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.internal.ClientFeatures;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Agility, third ability: Running Release keeps your speed through the draw and speeds running shots. */
class RunningReleaseTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillAgility.class));
    archery = new Archery(bench);
    bench.player.setSprinting(true);
    bench.player.setVelocity(Vec3.ZERO);
    bench.player.setMovement(new Vec3(0D, 0D, 0.4D));
  }

  @AfterEach
  void stop() {
    bench.close();
    AdaptPorts.uninstall(ClientFeatures.class);
    AdaptPorts.uninstall(MotionPort.class);
  }

  private void startDraw() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  /** Draws at the current pace and looses; without the client path the draw slows the archer to a crawl. */
  private FakeProjectile drawAndLoose() {
    startDraw();
    bench.player.setSprinting(false);
    bench.player.setMovement(new Vec3(0D, 0D, 0.08D));
    return archery.loose();
  }

  private RunningRelease ability() {
    return bench.handler("ranged", "agility", AbilitySlot.THIRD, RunningRelease.class);
  }

  private @Nullable AttributeMod drawSpeed() {
    return bench.player.modifier(Attributes.MOVEMENT_SPEED,
        AdaptAttributeService.get().modifierKey(ability().getId().toString(), RunningRelease.SPEED_SLOT));
  }

  private Kernels predicting() {
    Kernels kernels = new Kernels();
    AdaptPorts.install(MotionPort.class, kernels);
    AdaptPorts.install(ClientFeatures.class, new ClientFeatures() {
      @Override
      public boolean renders(PlayerRef viewer, ClientFeature feature) {
        return feature == ClientFeature.MOTION;
      }
    });
    return kernels;
  }

  @Test
  void aPredictingClientRunsTheStrideAtTheLevelsKeptShare() {
    Kernels kernels = predicting();
    bench.ability("ranged", "agility", AbilitySlot.THIRD, 1);
    assertThat(kernels.tuning).isNotNull();
    assertThat(kernels.tuning.scalar("share", 0D)).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(kernels.tuning.scalar("sprint", -1D)).isZero();

    bench.kit.learn("ranged", "agility", AbilitySlot.THIRD, 2);
    assertThat(kernels.tuning.scalar("share", 0D)).isCloseTo(0.75D, within(1.0E-9D));
  }

  @Test
  void theTopLevelStrideKeepsTheSprintThroughTheDrawStart() {
    Kernels kernels = predicting();
    bench.ability("ranged", "agility", AbilitySlot.THIRD, 3);

    assertThat(kernels.tuning.scalar("share", 0D)).isCloseTo(1D, within(1.0E-9D));
    assertThat(kernels.tuning.scalar("sprint", 0D)).isEqualTo(1D);
  }

  @Test
  void theStrideIsArmedOnlyWithALauncherInHand() {
    Kernels kernels = predicting();
    bench.ability("ranged", "agility", AbilitySlot.THIRD, 1);
    assertThat(kernels.charges).isEqualTo(1);

    bench.player.holding(new FakeItem(Id.minecraft("stick"), 1));
    bench.adapt.post(new PlayerItemHeldEvent(bench.player, 0, 1));
    bench.advance(1);

    assertThat(kernels.charges).isZero();
  }

  @Test
  void aPredictingClientGetsNoSpeedModifier() {
    predicting();
    bench.ability("ranged", "agility", AbilitySlot.THIRD, 3);

    startDraw();

    assertThat(drawSpeed()).isNull();
  }

  @Test
  void theVanillaFallbackNeverExceedsThirtyPercent() {
    bench.ability("ranged", "agility", AbilitySlot.THIRD, 1);
    startDraw();
    assertThat(drawSpeed()).isNotNull();
    assertThat(drawSpeed().amount()).isCloseTo(0.3D, within(1.0E-9D));

    bench.kit.learn("ranged", "agility", AbilitySlot.THIRD, 3);
    startDraw();
    assertThat(drawSpeed().amount()).isLessThanOrEqualTo(0.3D);
    assertThat(ability().fallbackSpeed(3)).isLessThanOrEqualTo(0.3D);
  }

  @Test
  void theFallbackGoesTheTickTheDrawIsLetGo() {
    bench.ability("ranged", "agility", AbilitySlot.THIRD, 2);
    startDraw();
    assertThat(drawSpeed()).isNotNull();

    bench.adapt.post(new PlayerStopUsingItemEvent(bench.player, bench.player.inventory().mainHand(), 6));

    assertThat(drawSpeed()).isNull();
  }

  @Test
  void theFallbackGoesOnHotbarChangeHandSwapDeathAndLogout() {
    bench.ability("ranged", "agility", AbilitySlot.THIRD, 2);
    List<Consumer<PlayerRef>> endings = new ArrayList<>();
    endings.add((PlayerRef p) -> bench.adapt.post(new PlayerItemHeldEvent(p, 0, 1)));
    endings.add((PlayerRef p) -> bench.adapt.post(new PlayerSwapHandItemsEvent(p, FakeItem.empty(), p.inventory().mainHand())));
    endings.add((PlayerRef p) -> bench.adapt.post(new PlayerDeathEvent(p, null, null, null, DamageCause.ENTITY_ATTACK,
        new ArrayList<>(), 0, false, false, 0, 0, 0)));
    endings.add((PlayerRef p) -> bench.adapt.post(new PlayerQuitEvent(p)));
    for (Consumer<PlayerRef> ending : endings) {
      startDraw();
      assertThat(drawSpeed()).isNotNull();
      ending.accept(bench.player);
      assertThat(drawSpeed()).isNull();
    }
  }

  @Test
  void theFallbackGoesWithTheArrow() {
    bench.ability("ranged", "agility", AbilitySlot.THIRD, 1);

    drawAndLoose();

    assertThat(drawSpeed()).isNull();
  }

  @Test
  void anArrowLoosedOnTheRunFliesFaster() {
    bench.ability("ranged", "agility", AbilitySlot.THIRD, 1);

    assertThat(drawAndLoose().velocity().length()).isCloseTo(3.3D, within(1.0E-6D));
  }

  @Test
  void anArrowLoosedFasterThanAWalkGainsWithoutASprintStart() {
    bench.ability("ranged", "agility", AbilitySlot.THIRD, 2);
    bench.player.setSprinting(false);
    startDraw();
    bench.player.setMovement(new Vec3(0D, 0D, 0.28D));

    assertThat(archery.loose().velocity().length()).isCloseTo(3.6D, within(1.0E-6D));
  }

  @Test
  void theTopLevelAddsThirtyPercent() {
    bench.ability("ranged", "agility", AbilitySlot.THIRD, 3);

    assertThat(drawAndLoose().velocity().length()).isCloseTo(3.9D, within(1.0E-6D));
  }

  @Test
  void aWalkingShotFliesAsUsual() {
    bench.ability("ranged", "agility", AbilitySlot.THIRD, 3);
    bench.player.setSprinting(false);
    bench.player.setMovement(new Vec3(0D, 0D, 0.2D));

    assertThat(drawAndLoose().velocity().length()).isCloseTo(3D, within(1.0E-6D));
  }

  @Test
  void unlearningRevokesTheStrideAndTheModifier() {
    Kernels kernels = predicting();
    bench.ability("ranged", "agility", AbilitySlot.THIRD, 2);
    assertThat(kernels.granted).isTrue();
    AdaptPorts.uninstall(ClientFeatures.class);
    startDraw();
    assertThat(drawSpeed()).isNotNull();

    bench.kit.learn("ranged", "agility", AbilitySlot.THIRD, 0);

    assertThat(kernels.granted).isFalse();
    assertThat(drawSpeed()).isNull();
  }

  /** A motion port that runs Running Release's kernel and keeps its tuning and charges. */
  private static final class Kernels implements MotionPort {
    private boolean granted;
    private @Nullable MotionTuning tuning;
    private int charges = -1;

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public void grant(PlayerRef player, Id kernel, MotionTuning tuning) {
      if (RangedFidelity.KERNEL_RUNNING_RELEASE.equals(kernel)) {
        granted = true;
        this.tuning = tuning;
      }
    }

    @Override
    public void revoke(PlayerRef player, Id kernel) {
      if (RangedFidelity.KERNEL_RUNNING_RELEASE.equals(kernel)) {
        granted = false;
      }
    }

    @Override
    public MotionState state(PlayerRef player, Id kernel) {
      return RangedFidelity.KERNEL_RUNNING_RELEASE.equals(kernel)
          ? new MotionState(Math.max(0, charges), 0, MotionState.IDLE.phase(), 0, Vec3.ZERO) : MotionState.IDLE;
    }

    @Override
    public void charge(PlayerRef player, Id kernel, int charges, int cooldownTicks) {
      if (RangedFidelity.KERNEL_RUNNING_RELEASE.equals(kernel)) {
        this.charges = charges;
      }
    }
  }
}
