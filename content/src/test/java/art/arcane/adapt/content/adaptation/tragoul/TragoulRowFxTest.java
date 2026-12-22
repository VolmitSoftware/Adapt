package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.server.hud.AbilityGlyphs;
import art.arcane.adapt.content.mutation.pairs.tragoul.TragoulCueSpy;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;

/** The arguments Trag'Oul's base adaptations send their cues, and the cooldowns they show. */
class TragoulRowFxTest {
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
    player = world.add(platform.player("Bleeder", 0.5D, 61D, 0.5D));
    player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    player.setHealth(20D);
    adapt = TestAdapt.start(platform, List.of(SkillTragOul.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void thornsTellTheRendererTheAttackersHeightAndShowTheReflectCooldown() {
    TragoulThorns thorns = learn(TragoulThorns.class, 3);
    FakeLiving zombie = zombie(0.5D, 2.5D);
    try (TragoulCueSpy spy = new TragoulCueSpy();
         MockedStatic<AbilityGlyphs> glyphs = mockStatic(AbilityGlyphs.class, CALLS_REAL_METHODS)) {
      hitBy(zombie);

      assertThat(spy.named("thorns")).hasSize(1);
      FxArgs args = spy.named("thorns").get(0).args();
      assertThat(args.number("h", -1D)).isEqualTo(zombie.height());
      assertThat(args.has("from")).isTrue();
      assertThat(args.has("defender")).isTrue();
      glyphs.verify(() -> AbilityGlyphs.cooldown(eq(player.uuid()), eq((Adaptation<?>) thorns), anyLong(), eq(1500L)), times(1));
    }
  }

  @Test
  void marrowArmorShowsItsInternalCooldownOncePerAbsorb() {
    TragoulMarrowArmor marrow = learn(TragoulMarrowArmor.class, 1);
    player.holding(platform.items().create(Id.minecraft("bone"), 16));
    try (MockedStatic<AbilityGlyphs> glyphs = mockStatic(AbilityGlyphs.class, CALLS_REAL_METHODS)) {
      adapt.post(new EntityDamageByEntityEvent(player, zombie(1.5D, 0.5D), zombie(1.5D, 0.5D), DamageCause.ENTITY_ATTACK,
          Id.minecraft("mob_attack"), 6D, false, FinalDamage.IDENTITY));

      glyphs.verify(() -> AbilityGlyphs.cooldown(eq(player.uuid()), eq((Adaptation<?>) marrow), anyLong(), anyLong()), times(1));
    }
  }

  @Test
  void marrowCrackPointsAtTheAttackerAndFallsBackToTheLookWithoutOne() {
    TragoulMarrowArmor marrow = learn(TragoulMarrowArmor.class, 1);
    FakeLiving zombie = zombie(3.5D, 0.5D);
    try (TragoulCueSpy spy = new TragoulCueSpy()) {
      TragoulMarrowArmor.shieldFx(marrow, player, zombie);
      TragoulMarrowArmor.shieldFx(marrow, player, null);

      List<TragoulCueSpy.Sent> sent = spy.named("marrow_crack");
      assertThat(sent).hasSize(2);
      assertThat(sent.get(0).args().number("dx", 0D)).isCloseTo(1D, within(1.0E-9D));
      assertThat(sent.get(0).args().number("dz", 1D)).isCloseTo(0D, within(1.0E-9D));
      assertThat(sent.get(1).args().has("dx")).isFalse();
    }
  }

  @Test
  void aNovaHitCarriesWhereTheCorpseLay() {
    TragoulCorpseExplosion nova = learn(TragoulCorpseExplosion.class, 1);
    FakeLiving zombie = zombie(3.5D, 0.5D);
    Loc corpse = new Loc(world, 0.5D, 61D, 0.5D);
    try (TragoulCueSpy spy = new TragoulCueSpy()) {
      TragoulCorpseExplosion.novaHitFx(nova, zombie, corpse, player);
      TragoulCorpseExplosion.novaFx(nova, corpse, 4D, false, TragoulNova.Affliction.WITHER, player);

      assertThat(spy.named("hit_flash").get(0).args().vector("from", null)).isEqualTo(corpse.position());
      FxArgs blast = spy.named("nova").get(0).args();
      assertThat(blast.flag("plagued")).isTrue();
      assertThat(blast.flag("withered")).isTrue();
    }
  }

  @Test
  void aPlagueNovaSpreadLeavesTheSplashWhileTheBearersStaysItsOwn() {
    TragoulPlagueBearer bearer = learn(TragoulPlagueBearer.class, 1);
    Loc corpse = new Loc(world, 0.5D, 61D, 0.5D);
    List<Loc> hosts = List.of(new Loc(world, 4.5D, 61D, 0.5D));
    try (TragoulCueSpy spy = new TragoulCueSpy()) {
      TragoulPlagueBearer.spreadFx(bearer, corpse, hosts, 6D, false, 1, 5.5D, player);
      TragoulPlagueBearer.spreadFx(bearer, corpse, hosts, 6D, false, 1, null, player);

      assertThat(spy.named("nova_plague_jump")).hasSize(1);
      assertThat(spy.named("nova_plague_jump").get(0).args().number("novaRadius", 0D)).isEqualTo(5.5D);
      assertThat(spy.named("plague_jump")).hasSize(1);
      assertThat(spy.named("plague_jump").get(0).args().has("novaRadius")).isFalse();
    }
  }

  @Test
  void theHeadingYawFollowsMotionThenTheLook() {
    player.setVelocity(new Vec3(1D, 0D, 0D));
    assertThat(TragoulCues.headingYaw(player)).isEqualTo(-90);
    player.setVelocity(Vec3.ZERO);
    player.moveTo(new Loc(world, 0.5D, 61D, 0.5D, 180F, 0F));
    assertThat(Math.abs(TragoulCues.headingYaw(player))).isEqualTo(180);
  }

  @Test
  void theHitSideIsALevelUnitVectorTowardTheAttacker() {
    FakeLiving zombie = zombie(0.5D, -3.5D);
    FxArgs args = TragoulCues.hitSide(FxArgs.builder(), player.location(), zombie).build();
    assertThat(args.number("hx", 9D)).isCloseTo(0D, within(1.0E-9D));
    assertThat(args.number("hz", 9D)).isCloseTo(-1D, within(1.0E-9D));
    assertThat(TragoulCues.hitSide(FxArgs.builder(), player.location(), null).build().has("hx")).isFalse();
  }

  private void hitBy(FakeLiving attacker) {
    adapt.post(new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
    platform.scheduler().advance(2);
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(world, x, 61D, z));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.setHealth(20D);
    return world.add(zombie);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("tragoul");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("tragoul").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new IllegalStateException(type.getSimpleName() + " is not registered");
  }
}
