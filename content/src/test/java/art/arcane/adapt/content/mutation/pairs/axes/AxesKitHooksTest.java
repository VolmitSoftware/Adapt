package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** The hooks AxesKit gives the pair abilities over Sundering Cleave, thrown axes and Bark Hide. */
class AxesKitHooksTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private EmptyHanded owner;
  private SunderingCleave cleave;
  private final AtomicBoolean live = new AtomicBoolean(true);

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillUnarmed.class));
    axes.bench.ability("axes", "unarmed", AbilitySlot.SECOND, 1);
    owner = axes.bench.handler("axes", "unarmed", AbilitySlot.SECOND, EmptyHanded.class);
    cleave = axes.bench.upgrade("axes", SunderingCleave.class, 1);
  }

  @AfterEach
  void stop() {
    live.set(false);
    axes.close();
  }

  @Test
  void extendAxeCountsMoreItemsAsAxes() {
    ItemRef stick = FakeItem.of("stick");
    assertThat(AxesKit.countsAsAxe(axes.bench.player, FakeItem.tool("iron_axe", 250))).isTrue();
    assertThat(AxesKit.countsAsAxe(axes.bench.player, stick)).isFalse();

    AxesKit.extendAxe(owner, (PlayerRef p, ItemRef item) -> live.get() && item.type().equals(stick.type()));

    assertThat(AxesKit.countsAsAxe(axes.bench.player, stick)).isTrue();
  }

  @Test
  void onCleaveRadiusRaisesTheRadiusAndOnCleaveTargetsAddsToTheArc() {
    FakeLiving primary = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    FakeLiving extra = MutationKit.zombie(axes.bench.world, 9.5D, 61D, -6.5D);
    double base = AxesKit.cleaveRadius(axes.bench.player);

    AxesKit.onCleaveRadius(owner, (PlayerRef p) -> live.get() ? base + 3D : 0D);
    AxesKit.onCleaveTargets(owner, (PlayerRef p, LivingRef struck) -> live.get() ? List.of(extra) : List.of());

    assertThat(AxesKit.cleaveRadius(axes.bench.player)).isEqualTo(base + 3D);
    assertThat(AxesKit.cleaveTargets(new AxeCleaveArc(cleave, () -> false), axes.bench.player, primary)).contains(extra);
  }

  @Test
  void onCleaveTargetsDropsClaimedExtras() {
    FakeLiving primary = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    FakeLiving named = MutationKit.zombie(axes.bench.world, 9.5D, 61D, -6.5D);
    named.setCustomName("Kept", true);
    FakeLiving open = MutationKit.zombie(axes.bench.world, -8.5D, 61D, -6.5D);

    AxesKit.onCleaveTargets(owner, (PlayerRef p, LivingRef struck) -> live.get() ? List.of(named, open) : List.of());

    List<LivingRef> targets = AxesKit.cleaveTargets(new AxeCleaveArc(cleave, () -> false), axes.bench.player, primary);
    assertThat(targets).contains(open);
    assertThat(targets).doesNotContain(named);
  }

  @Test
  void onCleaveAndOnShredKeepOneListenerPerOwner() {
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    AtomicInteger swings = new AtomicInteger();
    AtomicInteger shreds = new AtomicInteger();
    AtomicInteger stale = new AtomicInteger();
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    AxesKit.onCleave(owner, (PlayerRef p, SunderingCleave.Cleave swing) -> stale.incrementAndGet());
    AxesKit.onCleave(owner, (PlayerRef p, SunderingCleave.Cleave swing) -> swings.incrementAndGet());
    AxesKit.onShred(owner, (PlayerRef p, LivingRef target, int before, int after, int cap, double armor) -> {
      if (before == 0 && after == 1 && cap == cleave.getMaxStacks(1)) {
        shreds.incrementAndGet();
      }
    });

    axes.bench.kit.hit(axes.bench.player, zombie, 4D, false);

    assertThat(swings.get()).isEqualTo(1);
    assertThat(stale.get()).isZero();
    assertThat(shreds.get()).isEqualTo(1);
  }

  @Test
  void addSunderReturnsTheStacksGained() {
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);

    assertThat(AxesKit.addSunder(axes.bench.player, zombie, 2)).isEqualTo(2);
    assertThat(AxesKit.sunderStacks(axes.bench.player, zombie)).isEqualTo(2);
  }

  @Test
  void addBarkWithAHoldAddsStacks() {
    axes.learn("axes", AxeBarkHide.ID, AxeBarkHide.class, 1);

    assertThat(AxesKit.addBark(axes.bench.player, 1, 400)).isEqualTo(1);
    assertThat(AxesKit.barkStacks(axes.bench.player)).isEqualTo(1);
  }

  @Test
  void aSneakingThrowIsRememberedWhileTheAxeIsAway() {
    axes.bench.upgrade("axes", Worldsplitter.class, 1);
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    axes.bench.player.setSneaking(true);

    ProjectileRef thrown = axes.worldsplitterThrow();

    assertThat(thrown).isNotNull();
    assertThat(AxesKit.inFlight(axes.bench.player)).isTrue();
    assertThat(AxesKit.thrownSneaking(axes.bench.player, thrown.uuid())).isTrue();
  }

  @Test
  void strikeWithHitsWithAnAxeOutOfHandRunsTheArcAndWearsIt() {
    FakeLiving primary = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    FakeLiving bystander = MutationKit.zombie(axes.bench.world, 1.0D, 61D, 3.0D);
    ItemRef axe = FakeItem.tool("iron_axe", 250);
    axes.bench.player.holding(FakeItem.of("bow"));

    assertThat(AxesKit.strikeWith(axes.bench.player, axe, primary, 8D)).isTrue();
    axes.bench.platform.scheduler().advance(4);

    assertThat(primary.damageTaken()).isEqualTo(8D);
    assertThat(bystander.damageTaken()).isPositive();
    assertThat(cleave.stacks(axes.bench.player, primary)).isEqualTo(1);
    assertThat(axe.damage()).isEqualTo(1);
  }

  @Test
  void strikeWithANonAxeSkipsTheArc() {
    FakeLiving primary = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    FakeLiving bystander = MutationKit.zombie(axes.bench.world, 1.0D, 61D, 3.0D);

    assertThat(AxesKit.strikeWith(axes.bench.player, FakeItem.tool("iron_sword", 250), primary, 5D)).isTrue();
    axes.bench.platform.scheduler().advance(4);

    assertThat(primary.damageTaken()).isEqualTo(5D);
    assertThat(bystander.damageTaken()).isZero();
    assertThat(cleave.stacks(axes.bench.player, primary)).isZero();
  }

  @Test
  void strikeWithRefusesTheThrowerAndNothingIsHit() {
    assertThat(AxesKit.strikeWith(axes.bench.player, FakeItem.tool("iron_axe", 250), axes.bench.player, 5D)).isFalse();
  }
}
