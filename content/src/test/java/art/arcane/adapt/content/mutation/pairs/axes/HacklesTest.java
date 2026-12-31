package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.AbilityHitLiving;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

/** Axes leading Discovery, third ability: Hackles outlines unseen attackers and snaps the next throw onto one. */
class HacklesTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private SignatureBench bench;
  private final List<long[]> outlines = new CopyOnWriteArrayList<>();
  private final List<UUID> outlined = new CopyOnWriteArrayList<>();

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillDiscovery.class));
    bench = axes.bench;
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    AdaptPorts.install(MarkPort.class, new MarkPort() {
      @Override
      public boolean renders(PlayerRef viewer) {
        return true;
      }

      @Override
      public boolean entity(String channel, String key, PlayerRef viewer, EntityRef entity, MarkStyle style, int ticks) {
        outlined.add(entity.uuid());
        outlines.add(new long[]{viewer.uuid().equals(bench.player.uuid()) ? 1L : 0L, ticks});
        return true;
      }
    });
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(MarkPort.class);
    axes.close();
  }

  @Test
  void anAttackerInViewIsNotOutlined() {
    learn(1);
    FakeLiving ahead = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);

    target(ahead);

    assertThat(outlined).isEmpty();
  }

  @Test
  void anAttackerBehindIsOutlinedForThePlayerAlone() {
    learn(1);
    FakeLiving behind = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, -8.5D);

    target(behind);

    assertThat(outlined).containsExactly(behind.uuid());
    assertThat(outlines.get(0)[0]).isEqualTo(1L);
    assertThat(outlines.get(0)[1]).isEqualTo(80L);
  }

  @Test
  void theOutlineAndBonusGrowWithTheLevel() {
    Hackles hackles = learn(3);
    FakeLiving behind = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, -8.5D);

    target(behind);

    assertThat(outlines.get(0)[1]).isEqualTo(160L);
    assertThat(hackles.outlineTicks(2)).isEqualTo(120);
    assertThat(hackles.bonus(1)).isEqualTo(0.5D);
    assertThat(hackles.bonus(3)).isEqualTo(1.0D);
  }

  @Test
  void anAttackerBehindAWallIsOutlinedEvenAhead() {
    learn(1);
    FakeLiving ahead = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    bench.player.setLineOfSight(false);

    target(ahead);

    assertThat(outlined).containsExactly(ahead.uuid());
  }

  @Test
  void aPlayerDrawingABowFromBehindIsOutlined() {
    Hackles hackles = learn(1);
    FakePlayer archer = bench.platform.player("Archer", 0.5D, SignatureBench.Y, -10.5D);
    archer.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, -10.5D, 0F, 0F));
    archer.setHandRaised(true);
    archer.setActiveItem(new FakeItem(Id.minecraft("bow"), 1));

    hackles.onTick();
    bench.advance(1);

    assertThat(outlined).containsExactly(archer.uuid());
  }

  @Test
  void theDrawScanWaitsForAnAxeAndAcceptsItemsThatCountAsAxes() {
    Hackles hackles = learn(1);
    bench.player.holding(FakeItem.of("stick"));
    Loc behind = new Loc(bench.world, 0.5D, SignatureBench.Y, -10.5D);
    FakePlayer archer = bench.world.add(spy(new FakePlayer("Archer", behind)));
    archer.setHandRaised(true);
    archer.setActiveItem(FakeItem.of("bow"));

    hackles.onTick();
    verify(archer, never()).location();

    AxesKit.extendAxe(hackles, (player, item) -> item.type().equals(Id.minecraft("stick")));
    try {
      hackles.onTick();
      assertThat(outlined).containsExactly(archer.uuid());
    } finally {
      AxesKit.removeAxeExtension(hackles);
    }
  }

  @Test
  void aThrowWithinTheBendSnapsOntoTheAttacker() {
    learn(1);
    FakeLiving behind = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, -10.5D);
    target(behind);
    face(170F);

    ProjectileRef axe = throwAxe();
    Vec3 start = axe.velocity();
    double before = angle(start, toward(axe, behind));
    bench.advance(1);

    assertThat(angle(axe.velocity(), toward(axe, behind))).isLessThan(before);
  }

  @Test
  void aThrowWiderThanTheBendFliesStraight() {
    learn(1);
    FakeLiving behind = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, -10.5D);
    target(behind);
    face(145F);

    ProjectileRef axe = throwAxe();
    Vec3 start = axe.velocity();
    bench.advance(3);

    assertThat(angle(start, axe.velocity())).isLessThan(1.0E-6D);
  }

  @Test
  void aThrowMoreThanThreeSecondsAfterTurningFliesStraight() {
    Hackles hackles = learn(1);
    FakeLiving behind = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, -10.5D);
    target(behind);
    bench.player.holding(FakeItem.empty());
    face(170F);
    hackles.onTick();
    bench.advance(64);

    ProjectileRef axe = throwAxe();
    Vec3 start = axe.velocity();
    bench.advance(3);

    assertThat(angle(start, axe.velocity())).isLessThan(1.0E-6D);
  }

  @Test
  void theSnappedHitTakesTheBonusOnce() {
    learn(1);
    AbilityHitLiving behind = bench.world.add(new AbilityHitLiving(bench.adapt,
        bench.registry.getAdaptation(Worldsplitter.ID), Id.minecraft("zombie"), new Loc(bench.world, 0.5D, SignatureBench.Y, -10.5D)));
    behind.trait(EntityTrait.MONSTER);
    behind.trait(EntityTrait.ENEMY);
    behind.setAttributeBase(Attributes.MAX_HEALTH, 200D);
    behind.setHealth(200D);
    target(behind);
    face(175F);
    List<double[]> hits = damage(behind);

    ProjectileRef axe = throwAxe();
    axe.teleport(behind.location(), TeleportCause.PLUGIN);
    bench.adapt.post(new ProjectileHitEvent(axe, behind, null, null));
    bench.advance(6);

    assertThat(hits).isNotEmpty();
    assertThat(hits.get(0)[1] / hits.get(0)[0]).isCloseTo(1.5D, within(1.0E-6D));
    for (int i = 1; i < hits.size(); i++) {
      assertThat(hits.get(i)[1]).isCloseTo(hits.get(i)[0], within(1.0E-6D));
    }
  }

  private Hackles learn(int level) {
    bench.ability("axes", "discovery", AbilitySlot.THIRD, level);
    bench.upgrade("axes", Worldsplitter.class, 1);
    return bench.handler("axes", "discovery", AbilitySlot.THIRD, Hackles.class);
  }

  private void target(FakeLiving attacker) {
    bench.adapt.post(new EntityTargetEvent(attacker, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }

  private void face(float yaw) {
    Loc at = bench.player.location();
    bench.player.moveTo(new Loc(at.world(), at.x(), at.y(), at.z(), yaw, 0F));
  }

  private ProjectileRef throwAxe() {
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    ProjectileRef axe = axes.worldsplitterThrow();
    assertThat(axe).isNotNull();
    return axe;
  }

  /** Ability damage on {@code target}: the amount before any handler and after every one. */
  private List<double[]> damage(FakeLiving target) {
    List<double[]> seen = new ArrayList<>();
    double[] before = new double[1];
    Object owner = new Object();
    bench.adapt.bus().register(owner, EntityDamageByEntityEvent.class, EventPriority.LOWEST, false,
        (EntityDamageByEntityEvent e) -> {
          if (e.entity().uuid().equals(target.uuid()) && AbilityDamage.dealing()) {
            before[0] = e.damage();
          }
        });
    bench.adapt.bus().register(owner, EntityDamageByEntityEvent.class, EventPriority.MONITOR, false,
        (EntityDamageByEntityEvent e) -> {
          if (e.entity().uuid().equals(target.uuid()) && AbilityDamage.dealing()) {
            seen.add(new double[]{before[0], e.damage()});
          }
        });
    return seen;
  }

  private static Vec3 toward(ProjectileRef axe, FakeLiving target) {
    return target.location().position().add(0D, target.height() * 0.5D, 0D).subtract(axe.location().position());
  }

  private static double angle(Vec3 a, Vec3 b) {
    return Math.toDegrees(Math.acos(Math.max(-1D, Math.min(1D, a.normalize().dot(b.normalize())))));
  }
}
