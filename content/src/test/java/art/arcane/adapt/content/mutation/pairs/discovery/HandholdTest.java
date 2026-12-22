package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFindEvent;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.engine.fx.ViewerDisplayPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakePlacements;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Agility, first ability: Handhold pulls you onto the ledge you aim at and reads the climb. */
class HandholdTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ViewerDisplayPort.class);
    AdaptPorts.uninstall(WorldDataPort.class);
    bench.close();
  }

  @Test
  void aLedgeWithinReachPullsYouOnto() {
    Handhold handhold = ability(1);
    List<AdaptEffectEvent> grips = DiscoveryBench.cues(bench, "handhold");
    stone(2, Y, Y + 1);

    airborneAt(2.1D, Y + 1.8D);
    tick(handhold);

    assertThat(bench.player.velocity().y()).isPositive();
    assertThat(bench.player.velocity().x()).isPositive();
    assertThat(grips).singleElement().satisfies((AdaptEffectEvent event) ->
        assertThat(event.args().id("block", null)).isEqualTo(Id.minecraft("stone")));
  }

  @Test
  void aLedgeOneBlockTooHighDoesNothing() {
    Handhold handhold = ability(1);
    stone(2, Y, Y + 3);

    airborneAt(2.1D, Y + 3.8D);
    tick(handhold);

    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void theTopLevelReachesTheTallerLedge() {
    Handhold handhold = ability(3);
    stone(2, Y, Y + 3);

    airborneAt(2.1D, Y + 3.8D);
    tick(handhold);

    assertThat(bench.player.velocity().y()).isPositive();
  }

  @Test
  void aLedgeWithoutHeadroomDoesNothing() {
    Handhold handhold = ability(1);
    stone(2, Y, Y + 1);
    bench.world.set(new BlockPos(2, Y + 3, 0), FakeBlockState.of("stone"));

    airborneAt(2.1D, Y + 1.8D);
    tick(handhold);

    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void theLandingAfterAMantleTakesNoFallDamage() {
    Handhold handhold = ability(1);
    stone(2, Y, Y + 1);
    airborneAt(2.1D, Y + 1.8D);
    tick(handhold);

    EntityDamageEvent fall = bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), 6D,
        FinalDamage.IDENTITY));

    assertThat(fall.isCancelled()).isTrue();
  }

  @Test
  void aSecondMantleInsideTheCooldownIsRefused() {
    Handhold handhold = ability(1);
    List<AdaptEffectEvent> grips = DiscoveryBench.cues(bench, "handhold");
    stone(2, Y, Y + 1);
    airborneAt(2.1D, Y + 1.8D);
    tick(handhold);

    landAndJump(handhold);
    airborneAt(2.1D, Y + 1.8D);
    tick(handhold);

    assertThat(grips).hasSize(1);
  }

  @Test
  void oneMantlePerJump() {
    Handhold handhold = ability(1);
    handhold.getConfig().mantleCooldownMillis = 0L;
    List<AdaptEffectEvent> grips = DiscoveryBench.cues(bench, "handhold");
    stone(2, Y, Y + 1);
    airborneAt(2.1D, Y + 1.8D);
    tick(handhold);

    tick(handhold);
    landAndJump(handhold);
    airborneAt(2.1D, Y + 1.8D);
    tick(handhold);

    assertThat(grips).hasSize(2);
  }

  @Test
  void fromLevelTwoEachMantleRefundsAnAirDashCharge() {
    Handhold handhold = ability(2);
    Skyrunner sky = skyrunner(0);
    stone(2, Y, Y + 1);

    airborneAt(2.1D, Y + 1.8D);
    tick(handhold);

    assertThat(sky.charges.get(bench.player.uuid())).isEqualTo(1);
  }

  @Test
  void atLevelOneAMantleRefundsNoCharge() {
    Handhold handhold = ability(1);
    Skyrunner sky = skyrunner(0);
    stone(2, Y, Y + 1);

    airborneAt(2.1D, Y + 1.8D);
    tick(handhold);

    assertThat(sky.charges.get(bench.player.uuid())).isZero();
  }

  @Test
  void theFirstMantleOnNewGroundRefreshesEveryAirMoveAndTheSecondDoesNot() {
    Handhold handhold = ability(1);
    handhold.getConfig().mantleCooldownMillis = 0L;
    Skyrunner sky = skyrunner(0);
    int full = sky.getMidAirCharges(1);
    stone(2, Y, Y + 1);
    bench.adapt.post(new DiscoveryFindEvent(bench.player, bench.player.location(), null));

    airborneAt(2.1D, Y + 1.8D);
    tick(handhold);
    assertThat(sky.charges.get(bench.player.uuid())).isEqualTo(full);

    landAndJump(handhold);
    sky.setCharges(bench.player, 0, full);
    airborneAt(2.1D, Y + 1.8D);
    tick(handhold);

    assertThat(sky.charges.get(bench.player.uuid())).isZero();
  }

  @Test
  void aGroundedLookAtACliffTracesItsReachableLedges() {
    Lines lines = Lines.install();
    Handhold handhold = ability(1);
    handhold.getConfig().routeLookMillis = 0L;
    stone(2, Y, Y + 2);
    stone(3, Y, Y + 5);
    stone(4, Y, Y + 8);
    stone(5, Y, Y + 11);
    bench.player.setOnGround(true);
    aim(2.1D, Y + 1.5D);

    tick(handhold);
    tick(handhold);

    assertThat(lines.keys).containsExactly("route-0", "route-1", "route-2", "route-3");
    assertThat(lines.tops).containsExactly(Y + 3D, Y + 6D, Y + 9D, Y + 12D);
  }

  @Test
  void aPlacedLedgeInsideAClaimIsRefused() {
    Handhold handhold = ability(1);
    stone(2, Y, Y + 1);
    placed(2, Y + 1);
    Protector claim = claim();
    AdaptApi.protection().register(claim);
    try {
      airborneAt(2.1D, Y + 1.8D);
      tick(handhold);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void aNaturalLedgeInsideAClaimStillMantles() {
    Handhold handhold = ability(1);
    stone(2, Y, Y + 1);
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    Protector claim = claim();
    AdaptApi.protection().register(claim);
    try {
      airborneAt(2.1D, Y + 1.8D);
      tick(handhold);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(bench.player.velocity().y()).isPositive();
  }

  @Test
  void aPlacedLedgeOnUnclaimedLandStillMantles() {
    Handhold handhold = ability(1);
    stone(2, Y, Y + 1);
    placed(2, Y + 1);

    airborneAt(2.1D, Y + 1.8D);
    tick(handhold);

    assertThat(bench.player.velocity().y()).isPositive();
  }

  @Test
  void aPlayerWhoHasNotLearnedItStaysBelow() {
    bench.kit.mutate("discovery", "agility");
    Handhold handhold = bench.handler("discovery", "agility", AbilitySlot.FIRST, Handhold.class);
    stone(2, Y, Y + 1);

    airborneAt(2.1D, Y + 1.8D);
    tick(handhold);

    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
  }

  /** Skyrunner at level 1, airborne with {@code charges} mid-air charges left. */
  private Skyrunner skyrunner(int charges) {
    Skyrunner sky = bench.upgrade("agility", Skyrunner.class, 1);
    bench.player.setOnGround(false);
    sky.setCharges(bench.player, charges, sky.getMidAirCharges(1));
    return sky;
  }

  /** Records the block at {@code (x, y, 0)} as placed by another player. */
  private void placed(int x, int y) {
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    XpProvenance.recordPlacement(bench.world.blockAt(x, y, 0), null);
  }

  /** A claim that refuses every block placement. */
  private static Protector claim() {
    return new Protector() {
      @Override
      public String name() {
        return "claim";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim,
                            @Nullable Id adaptation) {
        return check != ProtectionCheck.BLOCK_PLACE;
      }
    };
  }

  private Handhold ability(int level) {
    bench.ability("discovery", "agility", AbilitySlot.FIRST, level);
    return bench.handler("discovery", "agility", AbilitySlot.FIRST, Handhold.class);
  }

  /** Stone from {@code fromY} to {@code toY} in the column at {@code (x, 0)}. */
  private void stone(int x, int fromY, int toY) {
    for (int y = fromY; y <= toY; y++) {
      bench.world.set(new BlockPos(x, y, 0), FakeBlockState.of("stone"));
    }
  }

  private void airborneAt(double x, double y) {
    bench.player.setOnGround(false);
    bench.player.setVelocity(Vec3.ZERO);
    aim(x, y);
  }

  /** Turns the player at the bench spot toward {@code (x, y, 0.5)}. */
  private void aim(double x, double y) {
    Loc feet = new Loc(bench.world, 0.5D, Y, 0.5D);
    Vec3 to = new Vec3(x, y, 0.5D).subtract(feet.add(0D, 1.62D, 0D).position());
    double flat = Math.sqrt((to.x() * to.x()) + (to.z() * to.z()));
    float yaw = (float) Math.toDegrees(Math.atan2(-to.x(), to.z()));
    float pitch = (float) Math.toDegrees(-Math.atan2(to.y(), flat));
    bench.player.moveTo(feet.withRotation(yaw, pitch));
  }

  private void landAndJump(Handhold handhold) {
    bench.player.setOnGround(true);
    tick(handhold);
    bench.player.setOnGround(false);
  }

  private void tick(Handhold handhold) {
    handhold.onTick();
    bench.advance(1);
  }

  /** Records the route lines the trace draws. */
  private static final class Lines implements ViewerDisplayPort {
    final List<String> keys = new CopyOnWriteArrayList<>();
    final List<Double> tops = new CopyOnWriteArrayList<>();

    static Lines install() {
      Lines lines = new Lines();
      AdaptPorts.install(ViewerDisplayPort.class, lines);
      return lines;
    }

    @Override
    public boolean showBlock(String channel, String key, PlayerRef viewer, Loc location, BlockStateRef block,
                             Rgb glowColor, int durationTicks) {
      return true;
    }

    @Override
    public boolean showLine(String channel, String key, PlayerRef viewer, Loc start, Loc end, BlockStateRef block,
                            Rgb glowColor, double thickness, int durationTicks) {
      keys.add(key);
      tops.add(Math.floor(end.y()));
      return true;
    }

    @Override
    public boolean showCuboid(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size,
                              BlockStateRef block, Rgb glowColor, int durationTicks) {
      return true;
    }

    @Override
    public boolean showPersistentBlock(String channel, String key, PlayerRef viewer, Loc location,
                                       BlockStateRef block, Rgb glowColor) {
      return true;
    }

    @Override
    public boolean isShowing(String channel, String key, UUID viewerId, Loc location) {
      return false;
    }

    @Override
    public void clearViewer(String channel, UUID viewerId) {
    }

    @Override
    public void clearViewerKey(String channel, String key, UUID viewerId) {
    }

    @Override
    public void clearChannel(String channel) {
    }
  }
}
