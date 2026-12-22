package art.arcane.adapt.content.adaptation.nether.upgraded;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class NetherUpgradeHooksTest {
  private static final Id WITHER_SKULL = Id.minecraft("wither_skull");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    world.environment(Environment.NETHER, 1L);
    player = platform.player("Cinder", 0.5D, 61D, 0.5D);
    player.setGameMode(GameMode.SURVIVAL);
    adapt = TestAdapt.start(platform, List.of(SkillNether.class, SkillStealth.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void witherKingReportsEachThrowAndStopsReportingOnceCancelled() {
    mutate();
    learn(WitherKing.class, 3);
    List<EntityRef> thrown = new ArrayList<>();
    Subscription subscription = WitherKing.onThrown(Id.adapt("test/thrown"),
        (PlayerRef p, EntityRef skull) -> thrown.add(skull));

    throwSkull(holdSkulls(2));
    subscription.cancel();

    assertThat(thrown).hasSize(1);
    assertThat(thrown.get(0).type()).isEqualTo(WITHER_SKULL);
  }

  @Test
  void witherKingCooldownReadsAndStarts() {
    mutate();
    WitherKing king = learn(WitherKing.class, 3);

    assertThat(king.ready(player)).isTrue();
    king.markThrown(player);

    assertThat(king.ready(player)).isFalse();
  }

  @Test
  void aFreeThrowSpendsNoSkullAndIgnoresTheCooldownOnce() {
    mutate();
    WitherKing king = learn(WitherKing.class, 3);
    king.markThrown(player);
    king.freeThrow(player, System.currentTimeMillis() + 60_000L);

    FakeItem skulls = holdSkulls(2);
    throwSkull(skulls);
    throwSkull(skulls);

    assertThat(player.inventory().mainHand().amount()).isEqualTo(2);
    assertThat(skullsInFlight()).isEqualTo(1L);
  }

  @Test
  void anExpiredFreeThrowChangesNothing() {
    mutate();
    WitherKing king = learn(WitherKing.class, 3);
    king.freeThrow(player, System.currentTimeMillis() - 1L);

    throwSkull(holdSkulls(2));

    assertThat(player.inventory().mainHand().amount()).isEqualTo(1);
  }

  @Test
  void throwFromConjuresASkullThenWaitsForTheCooldown() {
    mutate();
    WitherKing king = learn(WitherKing.class, 3);

    EntityRef first = king.throwFrom(player, true);
    EntityRef second = king.throwFrom(player, true);

    assertThat(first).isNotNull();
    assertThat(second).isNull();
    assertThat(skullsInFlight()).isEqualTo(1L);
  }

  @Test
  void throwFromWithoutConjuringNeedsAndSpendsASkull() {
    mutate();
    WitherKing king = learn(WitherKing.class, 3);
    assertThat(king.throwFrom(player, false)).isNull();

    FakeItem skulls = FakeItem.of("wither_skeleton_skull");
    skulls.setAmount(2);
    player.inventory().addItem(skulls);
    EntityRef skull = king.throwFrom(player, false);

    assertThat(skull).isNotNull();
    assertThat(remainingSkulls()).isEqualTo(1);
  }

  @Test
  void throwFromRefusesAPlayerWithoutWitherKing() {
    WitherKing king = upgrade(WitherKing.class);

    assertThat(king.throwFrom(player, true)).isNull();
  }

  @Test
  void skullFxPlaysWithoutThrowingAnything() {
    mutate();
    WitherKing king = learn(WitherKing.class, 1);
    FakeLiving zombie = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, 4D, 61D, 0D)));

    WitherKing.skullFx(king, player, player.eyeLocation(), zombie);

    assertThat(skullsInFlight()).isZero();
    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void brimstoneReportsTheAttackerItIgnites() {
    mutate();
    Brimstone brimstone = learn(Brimstone.class, 1);
    FakeLiving zombie = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, 1.5D, 61D, 0.5D)));
    zombie.trait(EntityTrait.MONSTER);
    AtomicReference<LivingRef> ignited = new AtomicReference<>();
    Subscription subscription = Brimstone.onIgnite((PlayerRef p, LivingRef attacker) -> ignited.set(attacker));
    try {
      adapt.post(new EntityDamageByEntityEvent(player, zombie, zombie, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"),
          3D, false, FinalDamage.IDENTITY));
    } finally {
      subscription.cancel();
    }

    zombie.setFireTicks(40);
    assertThat(ignited.get()).isSameAs(zombie);
    assertThat(NetherBurn.ignitedBy(zombie)).isEqualTo(player.uuid());
    assertThat(brimstone.getIgniteTicks(1)).isGreaterThan(0);
    assertThat(brimstone.getBlastReduction(1)).isGreaterThan(0D);
  }

  @Test
  void aForgivenHitOnAPiglinKeepsTheTruce() {
    mutate();
    Brimstone brimstone = learn(Brimstone.class, 1);
    FakeLiving piglin = world.add(new FakeLiving(Id.minecraft("piglin"), new Loc(world, 3D, 61D, 0D)));
    MobRef piglinMob = piglinMob();
    assertThat(brimstone.truce(player, piglinMob)).isTrue();

    brimstone.forgive(player, 60_000L);
    hitPiglin(piglin);

    assertThat(brimstone.truce(player, piglinMob)).isTrue();
    assertThat(target(piglin).isCancelled()).isTrue();

    hitPiglin(piglin);

    assertThat(brimstone.truce(player, piglinMob)).isFalse();
  }

  @Test
  void noTruceWithoutBrimstoneOrWithOtherMobs() {
    Brimstone brimstone = upgrade(Brimstone.class);
    MobRef piglin = piglinMob();
    MobRef hoglin = mock(MobRef.class);
    when(hoglin.type()).thenReturn(Id.minecraft("hoglin"));

    assertThat(brimstone.truce(player, piglin)).isFalse();
    mutate();
    learn(Brimstone.class, 1);
    assertThat(brimstone.truce(player, hoglin)).isFalse();
  }

  @Test
  void hellwalkerIsActiveOnlyOnceHeld() {
    Hellwalker hellwalker = upgrade(Hellwalker.class);
    assertThat(hellwalker.active(player)).isFalse();

    mutate();
    learn(Hellwalker.class, 1);

    assertThat(hellwalker.active(player)).isTrue();
  }

  private MobRef piglinMob() {
    MobRef piglin = mock(MobRef.class);
    when(piglin.type()).thenReturn(Id.minecraft("piglin"));
    return piglin;
  }

  private void hitPiglin(FakeLiving piglin) {
    adapt.post(new EntityDamageByEntityEvent(piglin, player, player, DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"),
        2D, false, FinalDamage.IDENTITY));
  }

  private EntityTargetEvent target(FakeLiving mob) {
    return adapt.post(new EntityTargetEvent(mob, player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }

  private FakeItem holdSkulls(int amount) {
    FakeItem skulls = FakeItem.of("wither_skeleton_skull");
    skulls.setAmount(amount);
    player.holding(skulls);
    return skulls;
  }

  private void throwSkull(FakeItem skulls) {
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, skulls, null, null, null,
        UseResult.DENY, UseResult.DEFAULT));
  }

  private int remainingSkulls() {
    int total = 0;
    for (int slot = 0; slot < player.inventory().size(); slot++) {
      if (player.inventory().item(slot) != null && player.inventory().item(slot).type().path().equals("wither_skeleton_skull")) {
        total += player.inventory().item(slot).amount();
      }
    }
    return total;
  }

  private long skullsInFlight() {
    return world.entities().stream().filter((EntityRef entity) -> entity.type().equals(WITHER_SKULL)).count();
  }

  private void mutate() {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("nether", "stealth")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("nether"), registry.getSkill("stealth"), "Cinder"))
        .isEqualTo(SkillMutations.Result.MUTATED);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A upgrade = upgrade(type);
    profile.getData().getSkillLine("nether").setAdaptation(upgrade, level);
    return upgrade;
  }

  private <A extends Adaptation<?>> A upgrade(Class<A> type) {
    return SkillHost.of(registry.getSkill("nether")).getUpgrades().stream().filter(type::isInstance).map(type::cast).findFirst()
        .orElseThrow();
  }
}
