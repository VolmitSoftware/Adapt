package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.event.block.BlockIgniteEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class NetherMasteriesTest {
  private static final Id WITHER = Id.minecraft("wither");
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");

  @TempDir
  Path data;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> nether;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Strider", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillNether.class));
    profile = adapt.join(player);
    player.setGameMode(GameMode.SURVIVAL);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    nether = registry.getSkill("nether");
    PlayerSkillLine line = profile.getData().getSkillLine("nether");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), nether)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void netherDeclaresFireproofAndWitherboundAndACapstone() {
    assertThat(nether.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(Fireproof.ID, Witherbound.ID);
    assertThat(nether.getMasteries()).allSatisfy((Mastery mastery) ->
        assertThat(mastery.members()).allMatch((Id member) -> nether.getAdaptations().stream()
            .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member))));
    assertThat(Masteries.perk(nether, Masteries.group(nether, Fireproof.ID))).contains("no fire", "50% of the knockback");
    assertThat(Masteries.perk(nether, Masteries.group(nether, Witherbound.ID))).contains("8 blocks");
    assertThat(Masteries.capstoneText(nether)).contains("lava", "hunger");
  }

  @Test
  void fireproofLeavesNoFireAndHalfTheKnockbackOfAWardedFireball() {
    buy(Fireproof.ID);
    learn(NetherGhastWard.class, 1);
    player.setFireTicks(80);

    EntityKnockbackEvent blast = fireball();

    assertThat(player.fireTicks()).isZero();
    assertThat(blast.knockback()).isEqualTo(new Vec3(0.5D, 0.25D, 0D));
  }

  @Test
  void fireproofPutsOutTheFireAWardedBlastLights() {
    buy(Fireproof.ID);
    learn(NetherGhastWard.class, 1);

    FakeProjectile ball = wardedFireball();

    assertThat(blastFire(ball).isCancelled()).isTrue();
    assertThat(blastFire(ball).isCancelled()).isTrue();
  }

  @Test
  void aWardedBlastStillLightsFireWithoutFireproof() {
    learn(NetherGhastWard.class, 1);

    FakeProjectile ball = wardedFireball();

    assertThat(blastFire(ball).isCancelled()).isFalse();
  }

  @Test
  void fireproofLeavesTheFireOfAnotherBlastAlone() {
    buy(Fireproof.ID);
    learn(NetherGhastWard.class, 1);
    wardedFireball();
    FakeProjectile other = world.add(new FakeProjectile(Id.minecraft("fireball"), new Loc(world, 30.5D, 62D, 0.5D)));

    assertThat(blastFire(other).isCancelled()).isFalse();
  }

  @Test
  void aWardedFireballKeepsItsFireAndKnockbackWithoutFireproof() {
    learn(NetherGhastWard.class, 1);
    player.setFireTicks(80);

    EntityKnockbackEvent blast = fireball();

    assertThat(player.fireTicks()).isPositive();
    assertThat(blast.knockback()).isEqualTo(new Vec3(1D, 0.5D, 0D));
  }

  @Test
  void fireproofLeavesOtherBlastsTheirKnockback() {
    buy(Fireproof.ID);
    learn(NetherGhastWard.class, 1);

    EntityKnockbackEvent blast = adapt.post(new EntityKnockbackEvent(player, EntityKnockbackEvent.Cause.EXPLOSION,
        new Vec3(1D, 0.5D, 0D)));

    assertThat(blast.knockback()).isEqualTo(new Vec3(1D, 0.5D, 0D));
  }

  @Test
  void witherboundSpreadsTheWitherOfAMobYouWitheredToMobsWithinItsRadius() {
    buy(Witherbound.ID);
    learn(NetherSkullYeet.class, 1);
    FakeLiving dead = mob(3.5D);
    FakeLiving near = mob(9.5D);
    FakeLiving far = mob(14.5D);

    witherAndKill(dead);

    assertThat(near.hasEffect(WITHER)).isTrue();
    assertThat(far.hasEffect(WITHER)).isFalse();
  }

  @Test
  void aWitheredMobSpreadsNothingWithoutWitherbound() {
    learn(NetherSkullYeet.class, 1);
    FakeLiving dead = mob(3.5D);
    FakeLiving near = mob(5.5D);

    witherAndKill(dead);

    assertThat(near.hasEffect(WITHER)).isFalse();
  }

  @Test
  void theCapstoneStopsLavaDoublingHungerDrain() {
    capstone();
    float start = underLava();

    player.setExhaustion(start + 1F);
    long until = System.currentTimeMillis() + 1600L;
    adapt.awaitTicks(() -> System.currentTimeMillis() >= until, 5000L);

    assertThat(player.exhaustion()).isEqualTo(start + 1F);
  }

  @Test
  void lavaStillDoublesHungerDrainWithEveryMasteryButNoCapstone() {
    buy(Fireproof.ID);
    buy(Witherbound.ID);
    float start = underLava();

    player.setExhaustion(start + 1F);
    adapt.awaitTicks(() -> player.exhaustion() >= start + 2F, 5000L);

    assertThat(player.exhaustion()).isEqualTo(start + 2F);
  }

  private float underLava() {
    world.set(0, 61, 0, "lava");
    world.set(0, 62, 0, "lava");
    adapt.awaitTicks(() -> player.hasEffect(FIRE_RESISTANCE), 5000L);
    return player.exhaustion();
  }

  /** A ghast's fireball hits the player; returns the knockback of its blast after the skill has seen it. */
  private EntityKnockbackEvent fireball() {
    wardedFireball();
    return adapt.post(new EntityKnockbackEvent(player, EntityKnockbackEvent.Cause.EXPLOSION, new Vec3(1D, 0.5D, 0D)));
  }

  /** A ghast's fireball that has just hit the player and been seen by the skill. */
  private FakeProjectile wardedFireball() {
    FakeLiving ghast = world.add(new FakeLiving(Id.minecraft("ghast"), new Loc(world, 12.5D, 70D, 0.5D)));
    FakeProjectile ball = world.add(new FakeProjectile(Id.minecraft("fireball"), new Loc(world, 1.5D, 62D, 0.5D)));
    ball.trait(EntityTrait.FIREBALL);
    ball.setShooter(ghast);
    adapt.post(new EntityDamageByEntityEvent(player, ball, ghast, DamageCause.PROJECTILE, Id.minecraft("fireball"), 6D,
        false, FinalDamage.IDENTITY));
    return ball;
  }

  /** The fire the blast of {@code ball} tries to light beside the player. */
  private BlockIgniteEvent blastFire(FakeProjectile ball) {
    return adapt.post(new BlockIgniteEvent(world.blockAt(1, 61, 0), BlockIgniteEvent.Cause.EXPLOSION, null, ball));
  }

  private void witherAndKill(FakeLiving dead) {
    FakeProjectile skull = world.add(new FakeProjectile(NetherSkullToss.WITHER_SKULL, new Loc(world, 2.5D, 62D, 0.5D)));
    skull.setShooter(player);
    adapt.post(new EntityDamageByEntityEvent(dead, skull, player, DamageCause.PROJECTILE, Id.minecraft("wither_skull"), 1D,
        false, FinalDamage.IDENTITY));
    dead.addEffect(EffectInstance.of(WITHER, 200, 1));
    adapt.post(new EntityDeathEvent(dead, player, skull, player, DamageCause.WITHER, List.of(), 0));
  }

  private FakeLiving mob(double x) {
    FakeLiving mob = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, x, 61D, 0.5D)));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    return mob;
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), nether, Masteries.group(nether, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void capstone() {
    buy(Fireproof.ID);
    buy(Witherbound.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), nether)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private <A extends Adaptation<?>> void learn(Class<A> type, int level) {
    A adaptation = nether.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("nether").setAdaptation(adaptation, level);
  }
}
