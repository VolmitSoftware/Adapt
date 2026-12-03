package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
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

/** Silent Step calls off only mobs that never noticed the player, and never the mobs its blacklist names. */
class StealthCoreTargetingTest {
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
    player = platform.player("Shade", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillStealth.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void anInvisibilityPotionDoesNotHideFromABlacklistedMob() {
    learn(1);
    player.addEffect(EffectInstance.of(Id.minecraft("invisibility"), 600, 0));

    assertThat(target(mob("warden", 3.5D), EntityTargetEvent.Reason.CLOSEST_PLAYER).isCancelled()).isFalse();
    assertThat(target(mob("zombie", 3.5D), EntityTargetEvent.Reason.CLOSEST_PLAYER).isCancelled()).isTrue();
  }

  @Test
  void anInvisiblePlayerGetsNoBackstabBonusOnABlacklistedMob() {
    learn(3);
    player.addEffect(EffectInstance.of(Id.minecraft("invisibility"), 600, 0));
    StealthRewardGuardsTest.TestMob warden = mob("warden", 2.5D);

    assertThat(strike(warden, 5D).damage()).isEqualTo(5D);
  }

  @Test
  void aMobThePlayerHitKeepsTargetingThemWhileTheySneak() {
    learn(1);
    sneak();
    StealthRewardGuardsTest.TestMob struck = mob("zombie", 2.5D);
    struck.moveTo(struck.location().withRotation(-90F, 0F));
    StealthRewardGuardsTest.TestMob bystander = mob("zombie", -2.5D);
    bystander.moveTo(bystander.location().withRotation(90F, 0F));

    strike(struck, 1D);

    assertThat(target(struck, EntityTargetEvent.Reason.CLOSEST_PLAYER).isCancelled()).isFalse();
    assertThat(target(bystander, EntityTargetEvent.Reason.TARGET_ATTACKED_ENTITY).isCancelled()).isFalse();
    assertThat(target(bystander, EntityTargetEvent.Reason.CLOSEST_PLAYER).isCancelled()).isTrue();
  }

  @Test
  void aDetectedPlayerIsNotShieldedFromTargeting() {
    learn(1);
    StealthRewardGuardsTest.TestMob watcher = mob("zombie", 3.5D);
    watcher.moveTo(watcher.location().withRotation(90F, 0F));
    sneak();
    adapt.awaitTicks(() -> !target(watcher, EntityTargetEvent.Reason.CLOSEST_PLAYER).isCancelled(), 5_000L);

    assertThat(target(watcher, EntityTargetEvent.Reason.CLOSEST_PLAYER).isCancelled()).isFalse();
  }

  @Test
  void sneakingSoftensAFallByAFewBlocksPerLevel() {
    StealthCore core = learn(2);
    player.setAttributeBase(Attributes.SAFE_FALL_DISTANCE, 3D);
    sneak();

    assertThat(player.attributeValue(Attributes.SAFE_FALL_DISTANCE))
        .isEqualTo(3D + (2 * core.getConfig().safeFallBlocksPerLevel));
    assertThat(core.getConfig().safeFallBlocksPerLevel).isLessThan(10D);
  }

  private StealthCore learn(int level) {
    Skill<?> skill = adapt.core().getAdaptServer().getSkillRegistry().getSkill("stealth");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof StealthCore core) {
        profile.getData().getSkillLine("stealth").setAdaptation(adaptation, level);
        return core;
      }
    }
    throw new AssertionError("No Silent Step");
  }

  private void sneak() {
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
  }

  private StealthRewardGuardsTest.TestMob mob(String type, double x) {
    StealthRewardGuardsTest.TestMob mob = world.add(new StealthRewardGuardsTest.TestMob(Id.minecraft(type),
        new Loc(world, 0.5D + x, 61D, 0.5D)));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    mob.setAttributeBase(Attributes.MAX_HEALTH, 500D);
    return mob;
  }

  private EntityTargetEvent target(StealthRewardGuardsTest.TestMob mob, EntityTargetEvent.Reason reason) {
    return adapt.post(new EntityTargetEvent(mob, player, reason));
  }

  private EntityDamageByEntityEvent strike(StealthRewardGuardsTest.TestMob target, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
