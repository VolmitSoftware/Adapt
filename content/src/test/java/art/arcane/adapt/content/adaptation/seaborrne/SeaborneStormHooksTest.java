package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Storm Strike's hooks: strikes for unseen hits, pair bolts, listeners, wet overrides, soaks and copied throws. */
class SeaborneStormHooksTest {
  private static final double HIT = 5D;
  private static final Id TEST_SOURCE = Id.adapt("test/storm_hooks");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private final List<Subscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Stormcaller", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSeaborne.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    subscriptions.forEach(Subscription::cancel);
    SeaborneWet.forgetAll();
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void strikeAtNeedsTheWetGateAndDealsStormDamage() {
    SeaborneStormStrike storm = openStorm(learn(SeaborneStormStrike.class, 1));
    FakeLiving zombie = zombie(2.5D);

    assertThat(storm.strikeAt(player, zombie)).isFalse();

    player.setInWater(true);
    assertThat(storm.strikeAt(player, zombie)).isTrue();
    platform.scheduler().advance(1);
    assertThat(zombie.damageTaken()).isCloseTo(storm.getDamage(1, false), within(1.0E-9D));
    assertThat(platform.world().lightningStrikes()).hasSize(1);
  }

  @Test
  void aPairStrikeSkipsTheWetGateButRefusesFlagsAndTheAttacker() {
    SeaborneStormStrike storm = learn(SeaborneStormStrike.class, 1);
    FakeLiving zombie = zombie(2.5D);

    assertThat(storm.strike(player, zombie, 0.5D, new SeaborneStormStrike.Flags(true, false, false))).isFalse();
    assertThat(storm.strike(player, player, 1D, SeaborneStormStrike.Flags.NONE)).isFalse();
    assertThat(storm.strike(player, zombie, 0.5D, SeaborneStormStrike.Flags.NONE)).isTrue();
    platform.scheduler().advance(1);
    assertThat(zombie.damageTaken()).isCloseTo(storm.getDamage(1, false) * 0.5D, within(1.0E-9D));
  }

  @Test
  void aWetOverrideLetsADryHitStrikeAndListenersHearIt() {
    openStorm(learn(SeaborneStormStrike.class, 1));
    FakeLiving zombie = zombie(2.5D);
    List<Boolean> overridden = new ArrayList<>();
    List<UUID> lit = new ArrayList<>();
    subscriptions.add(SeaborneStormStrike.onStrike((PlayerRef attacker, LivingRef target, double damage, boolean over,
                                                    ItemRef weapon) -> overridden.add(over)));
    SeaborneStormStrike.onLightning(TEST_SOURCE, (PlayerRef attacker, LivingRef target) -> lit.add(target.uuid()));
    assertThat(melee(zombie)).isEqualTo(HIT);

    Subscription wet = SeaborneStormStrike.wetOverride(TEST_SOURCE, (PlayerRef attacker, LivingRef target) -> true);
    subscriptions.add(wet);
    assertThat(melee(zombie)).isGreaterThan(HIT);
    assertThat(overridden).containsExactly(true);
    assertThat(lit).containsExactly(zombie.uuid());

    wet.cancel();
    assertThat(melee(zombie(4.5D))).isEqualTo(HIT);
    SeaborneStormStrike.onLightning(TEST_SOURCE, (PlayerRef attacker, LivingRef target) -> {
    });
  }

  @Test
  void aTargetSoakedForThePlayerIsStruckDryButNotForAnother() {
    openStorm(learn(SeaborneStormStrike.class, 1));
    FakeLiving zombie = zombie(2.5D);

    SeaborneStormStrike.soakedBy(zombie.uuid(), UUID.randomUUID(), System.currentTimeMillis() + 10_000L);
    assertThat(melee(zombie)).isEqualTo(HIT);

    SeaborneStormStrike.soakedBy(zombie.uuid(), player.uuid(), System.currentTimeMillis() + 10_000L);
    assertThat(melee(zombie)).isGreaterThan(HIT);
  }

  @Test
  void aCopiedTridentNeverCallsTheStorm() {
    openStorm(learn(SeaborneStormStrike.class, 1));
    player.setInWater(true);
    FakeLiving zombie = zombie(2.5D);
    FakeProjectile copy = platform.world().add(new FakeProjectile(SeaborneTridents.TRIDENT, new Loc(platform.world(), 1.5D, 62D, 0.5D)));
    copy.setShooter(player);
    copy.setItem(FakeItem.tool("trident", 250));
    RangedProjectiles.markCopy(copy);

    double dealt = adapt.post(new EntityDamageByEntityEvent(zombie, copy, player, DamageCause.PROJECTILE,
        Id.minecraft("trident"), HIT, false, FinalDamage.IDENTITY)).damage();

    assertThat(dealt).isEqualTo(HIT);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = registry.getSkill("seaborne").getAdaptations().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("seaborne").setAdaptation(adaptation, level);
    return adaptation;
  }

  private static SeaborneStormStrike openStorm(SeaborneStormStrike storm) {
    storm.getConfig().strikeGapMillis = 0L;
    storm.getConfig().targetStrikeGapMillis = 0L;
    return storm;
  }

  private FakeLiving zombie(double x) {
    FakeLiving zombie = platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), x, 61D, 0.5D)));
    zombie.trait(EntityTrait.ENEMY);
    return zombie;
  }

  private double melee(FakeLiving target) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), HIT, false, FinalDamage.IDENTITY)).damage();
  }
}
