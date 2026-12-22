package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.testkit.XpPaid;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class NetherHooksTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    world.environment(Environment.NETHER, 1L);
    player = platform.player("Ember", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillNether.class));
    profile = adapt.join(player);
    player.setGameMode(GameMode.SURVIVAL);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void anEchoSkullFliesWithoutCostOrXpAndBreaksNoBlocks() {
    NetherSkullYeet yeet = learn(NetherSkullYeet.class, 1);

    EntityRef skull = NetherSkullToss.launchEcho(yeet, player);
    EntityExplodeEvent explosion = new EntityExplodeEvent(skull, skull.location(), new ArrayList<>(List.of(stone())), 1F);
    NetherSkullToss.protectBlocks(yeet, explosion);

    assertThat(skull).isNotNull();
    assertThat(NetherSkullToss.isThrownSkull(skull)).isTrue();
    assertThat(explosion.blocks()).isEmpty();
    assertThat(XpPaid.by(profile, yeet)).isZero();
  }

  @Test
  void aFreeSkullsVanillaBlastSparesTheThrowerAndWhatItsFilterRefuses() {
    NetherSkullYeet yeet = learn(NetherSkullYeet.class, 1);
    FakeLiving villager = world.add(new FakeLiving(Id.minecraft("villager"), new Loc(world, 3D, 61D, 0D)));
    FakeLiving zombie = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, 3D, 61D, 1D)));
    zombie.trait(EntityTrait.MONSTER);

    EntityRef skull = NetherSkullToss.free(yeet).launchFree(player, player.eyeLocation(), new Vec3(1D, 0D, 0D), 8D, 2.5D, 1,
        100, (LivingRef living) -> living.type().equals(Id.minecraft("zombie")), null);

    assertThat(NetherSkullToss.spares(yeet, blast(skull, villager), false)).isTrue();
    assertThat(NetherSkullToss.spares(yeet, blast(skull, player), false)).isTrue();
    assertThat(NetherSkullToss.spares(yeet, blast(skull, zombie), false)).isFalse();
  }

  @Test
  void aRealFreeSkullAddsItsBonusesAndReportsOnlyToItsOwnCallback() {
    NetherSkullYeet yeet = learn(NetherSkullYeet.class, 1);
    FakeLiving struck = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, 3D, 61D, 0D)));
    struck.trait(EntityTrait.MONSTER);
    AtomicReference<List<LivingRef>> blasted = new AtomicReference<>();
    NetherSkullToss.onBlast("hooks-test", (NetherSkullToss.Impact impact, List<LivingRef> victims) -> blasted.set(victims));
    AtomicReference<ThrownSpec> spec = new AtomicReference<>();
    Thrown thrown = realPort(spec);
    try {
      AtomicReference<NetherSkullToss.Impact> own = new AtomicReference<>();
      EntityRef skull = NetherSkullToss.free(yeet).launchFree(player, player.eyeLocation(), new Vec3(1D, 0D, 0D), 2D, 1D,
          own::set);
      spec.get().onHit().accept(new ThrownHit(thrown, struck, null, struck.location(), Vec3.ZERO));

      assertThat(skull).isSameAs(thrown.entity());
      assertThat(struck.damageTaken()).isCloseTo(NetherSkullToss.DIRECT_DAMAGE + 2D, within(1.0E-9D));
      assertThat(own.get()).isNotNull();
      assertThat(blasted.get()).isNull();
    } finally {
      AdaptPorts.uninstall(ThrownPort.class);
    }
  }

  @Test
  void aPaidRealThrowReportsItsBlastVictimsStruckFirst() {
    NetherSkullYeet yeet = learn(NetherSkullYeet.class, 1);
    FakeLiving struck = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, 3D, 61D, 0D)));
    FakeLiving near = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, 3D, 61D, 1D)));
    struck.trait(EntityTrait.MONSTER);
    near.trait(EntityTrait.MONSTER);
    AtomicReference<List<LivingRef>> blasted = new AtomicReference<>();
    NetherSkullToss.onBlast("hooks-test", (NetherSkullToss.Impact impact, List<LivingRef> victims) -> blasted.set(victims));
    AtomicReference<ThrownSpec> spec = new AtomicReference<>();
    Thrown thrown = realPort(spec);
    try {
      NetherSkullToss toss = new NetherSkullToss(yeet);
      AtomicReference<EntityRef> launched = new AtomicReference<>();
      toss.onLaunch((PlayerRef thrower, EntityRef skull) -> launched.set(skull));
      EntityRef skull = toss.throwNow(player, 0D);
      spec.get().onHit().accept(new ThrownHit(thrown, struck, null, struck.location(), Vec3.ZERO));

      assertThat(launched.get()).isSameAs(skull);
      assertThat(blasted.get()).containsExactly(struck, near);
    } finally {
      AdaptPorts.uninstall(ThrownPort.class);
    }
  }

  @Test
  void aTossCooldownReadsAndStarts() {
    NetherSkullToss toss = new NetherSkullToss(learn(NetherSkullYeet.class, 1));

    assertThat(toss.ready(player, 10_000L)).isTrue();
    toss.markThrown(player, 10_000L);

    assertThat(toss.ready(player, 10_000L)).isFalse();
  }

  @Test
  void magmaSkinReportsTheAttackerItSetsAlight() {
    learn(NetherMagmaSkin.class, 2);
    player.setFireTicks(100);
    FakeLiving zombie = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, 1.5D, 61D, 0.5D)));
    zombie.trait(EntityTrait.MONSTER);
    AtomicReference<LivingRef> ignited = new AtomicReference<>();
    Subscription subscription = NetherMagmaSkin.onIgnite((PlayerRef p, LivingRef attacker) -> ignited.set(attacker));
    try {
      adapt.post(new EntityDamageByEntityEvent(player, zombie, zombie, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"),
          3D, false, FinalDamage.IDENTITY));
    } finally {
      subscription.cancel();
    }

    zombie.setFireTicks(40);
    assertThat(ignited.get()).isSameAs(zombie);
    assertThat(NetherBurn.ignitedBy(zombie)).isEqualTo(player.uuid());
  }

  @Test
  void netherrackMasonGivesItsSpeedOnlyToItsBlocks() {
    NetherNetherrackMason mason = adaptation(NetherNetherrackMason.class);
    assertThat(mason.speedBonus(player, Id.minecraft("netherrack"))).isZero();

    learn(NetherNetherrackMason.class, 2);

    assertThat(mason.speedBonus(player, Id.minecraft("netherrack"))).isGreaterThan(0D);
    assertThat(mason.speedBonus(player, Id.minecraft("stone"))).isZero();
  }

  @Test
  void witherHarvestAddsBonesAndCoalAndNoSecondSkull() {
    NetherWitherHarvest harvest = learn(NetherWitherHarvest.class, 4);
    FakeLiving skeleton = world.add(new FakeLiving(Id.minecraft("wither_skeleton"), new Loc(world, 3D, 61D, 0D)));
    List<ItemRef> drops = new ArrayList<>(List.of(FakeItem.of("wither_skeleton_skull")));

    assertThat(harvest.harvest(player, skeleton, drops)).isTrue();

    assertThat(drops).extracting((ItemRef drop) -> drop.type().path())
        .containsExactly("wither_skeleton_skull", "bone", "coal");
    assertThat(XpPaid.by(profile, harvest)).isZero();
  }

  @Test
  void witherHarvestRefusesAnOwnerWithoutItAndOtherCreatures() {
    NetherWitherHarvest harvest = adaptation(NetherWitherHarvest.class);
    FakeLiving skeleton = world.add(new FakeLiving(Id.minecraft("wither_skeleton"), new Loc(world, 3D, 61D, 0D)));
    FakeLiving zombie = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, 3D, 61D, 1D)));
    List<ItemRef> drops = new ArrayList<>();

    assertThat(harvest.harvest(player, skeleton, drops)).isFalse();
    learn(NetherWitherHarvest.class, 1);
    assertThat(harvest.harvest(player, zombie, drops)).isFalse();
    assertThat(drops).isEmpty();
  }

  private Thrown realPort(AtomicReference<ThrownSpec> spec) {
    FakeProjectile flying = world.add(new FakeProjectile(NetherSkullToss.WITHER_SKULL, player.location()));
    Thrown thrown = mock(Thrown.class);
    when(thrown.entity()).thenReturn(flying);
    AdaptPorts.install(ThrownPort.class, new ThrownPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public Optional<Thrown> throwItem(EntityRef thrower, ItemRef item, Loc from, Vec3 velocity, ThrownSpec given) {
        spec.set(given);
        return Optional.of(thrown);
      }
    });
    return thrown;
  }

  private EntityDamageByEntityEvent blast(EntityRef skull, EntityRef victim) {
    return new EntityDamageByEntityEvent(victim, skull, player, DamageCause.ENTITY_EXPLOSION, Id.minecraft("explosion"), 4D,
        false, FinalDamage.IDENTITY);
  }

  private BlockRef stone() {
    world.set(2, 61, 2, "netherrack");
    return world.blockAt(2, 61, 2);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = adaptation(type);
    profile.getData().getSkillLine("nether").setAdaptation(adaptation, level);
    return adaptation;
  }

  private <A extends Adaptation<?>> A adaptation(Class<A> type) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("nether");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        return type.cast(adaptation);
      }
    }
    throw new IllegalStateException(type.getName());
  }
}
