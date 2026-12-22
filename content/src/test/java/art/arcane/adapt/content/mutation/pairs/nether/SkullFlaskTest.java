package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SkullFlaskTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id HARMING = Id.minecraft("instant_damage");
  private static final Id WITHER_SKULL = Id.minecraft("wither_skull");

  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillBrewing.class, "brewing");
    nether.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    nether.bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    nether.bench.platform.host().effect(HARMING, EffectCategory.HARMFUL, true);
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void theSneakThrowSpendsThePotionNotASkullAndLaunchesASkull() {
    nether.learn(AbilitySlot.SECOND, 1, SkullFlask.class);
    nether.bench.player.holding(potion("splash_potion", POISON, 400, 2));

    PlayerInteractEvent click = sneakClick();

    assertThat(nether.bench.player.inventory().mainHand().amount()).isEqualTo(1);
    assertThat(skull()).isNotNull();
    assertThat(click.isUseDenied()).isTrue();
    assertThat(nether.bench.count(Id.minecraft("wither_skeleton_skull"))).isZero();
  }

  @Test
  void theCloudGivesThePotionAtFullLengthWhereTheSkullLands() {
    nether.learn(AbilitySlot.SECOND, 1, SkullFlask.class);
    nether.bench.player.holding(potion("lingering_potion", POISON, 400, 1));
    FakeLiving struck = nether.zombie(6D, 0.5D);
    FakeLiving beside = nether.zombie(7.5D, 0.5D);
    FakeLiving far = nether.zombie(20D, 0.5D);

    sneakClick();
    nether.hitEntity(skull(), struck);

    assertThat(struck.effect(POISON).durationTicks()).isEqualTo(400);
    assertThat(beside.effect(POISON).durationTicks()).isEqualTo(400);
    assertThat(far.hasEffect(POISON)).isFalse();
  }

  @Test
  void aSecondThrowInsideTheCooldownIsAPlainThrow() {
    nether.learn(AbilitySlot.SECOND, 1, SkullFlask.class);
    nether.bench.player.holding(potion("splash_potion", POISON, 400, 3));

    sneakClick();
    PlayerInteractEvent second = sneakClick();

    assertThat(nether.bench.player.inventory().mainHand().amount()).isEqualTo(2);
    assertThat(second.isUseDenied()).isFalse();
  }

  @Test
  void aStandingThrowIsLeftToVanilla() {
    nether.learn(AbilitySlot.SECOND, 1, SkullFlask.class);
    nether.bench.player.holding(potion("splash_potion", POISON, 400, 2));

    PlayerInteractEvent click = click(false);

    assertThat(nether.bench.player.inventory().mainHand().amount()).isEqualTo(2);
    assertThat(click.isUseDenied()).isFalse();
    assertThat(skull()).isNull();
  }

  @Test
  void theCloudGrowsWithTheLevel() {
    nether.learn(AbilitySlot.SECOND, 3, SkullFlask.class);
    nether.bench.player.holding(potion("splash_potion", POISON, 400, 1));
    FakeLiving struck = nether.zombie(6D, 0.5D);
    FakeLiving edge = nether.zombie(9.8D, 0.5D);

    sneakClick();
    nether.hitEntity(skull(), struck);

    assertThat(edge.hasEffect(POISON)).isTrue();
  }

  @Test
  void theLevelOneCloudStopsShortOfTheTopLevelEdge() {
    nether.learn(AbilitySlot.SECOND, 1, SkullFlask.class);
    nether.bench.player.holding(potion("splash_potion", POISON, 400, 1));
    FakeLiving struck = nether.zombie(6D, 0.5D);
    FakeLiving edge = nether.zombie(9.8D, 0.5D);

    sneakClick();
    nether.hitEntity(skull(), struck);

    assertThat(edge.hasEffect(POISON)).isFalse();
  }

  @Test
  void aVillagerInTheCloudIsSpared() {
    nether.learn(AbilitySlot.SECOND, 3, SkullFlask.class);
    nether.bench.player.holding(potion("splash_potion", POISON, 400, 1));
    FakeLiving struck = nether.zombie(6D, 0.5D);
    FakeLiving villager = nether.mob("villager", 7D, 0.5D);

    sneakClick();
    nether.hitEntity(skull(), struck);

    assertThat(villager.hasEffect(POISON)).isFalse();
  }

  @Test
  void aHelpfulPotionGivesTheThrowerItsEffect() {
    nether.learn(AbilitySlot.SECOND, 1, SkullFlask.class);
    nether.bench.player.holding(potion("splash_potion", SPEED, 600, 1));
    FakeLiving struck = nether.zombie(6D, 0.5D);

    sneakClick();
    nether.bench.player.moveTo(new Loc(nether.bench.world, 6D, SignatureBench.Y, 0.5D));
    nether.hitEntity(skull(), struck);

    assertThat(nether.bench.player.effect(SPEED).durationTicks()).isEqualTo(600);
    assertThat(struck.hasEffect(SPEED)).isFalse();
  }

  @Test
  void harmingHealsTheUndeadAsVanillaDoes() {
    nether.learn(AbilitySlot.SECOND, 1, SkullFlask.class);
    nether.bench.player.holding(potion("splash_potion", HARMING, 1, 1));
    FakeLiving zombie = nether.zombie(6D, 0.5D);
    zombie.trait(EntityTrait.UNDEAD);
    zombie.setHealth(10D);
    FakeLiving piglin = nether.mob("piglin", 7D, 0.5D);
    piglin.trait(EntityTrait.ENEMY);

    sneakClick();
    nether.hitEntity(skull(), zombie);

    assertThat(zombie.health()).isCloseTo(16D, within(1.0E-9D));
    assertThat(piglin.damageTaken()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void aPlayerWithoutTheMutationThrowsAPlainPotion() {
    nether.mutateOnly();
    nether.bench.player.holding(potion("splash_potion", POISON, 400, 2));

    PlayerInteractEvent click = sneakClick();

    assertThat(nether.bench.player.inventory().mainHand().amount()).isEqualTo(2);
    assertThat(click.isUseDenied()).isFalse();
  }

  private PlayerInteractEvent sneakClick() {
    return click(true);
  }

  private PlayerInteractEvent click(boolean sneaking) {
    nether.bench.player.setSneaking(sneaking);
    return nether.bench.adapt.post(new PlayerInteractEvent(nether.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        nether.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private FakeProjectile skull() {
    for (EntityRef entity : nether.bench.world.entities()) {
      if (entity instanceof FakeProjectile projectile && WITHER_SKULL.equals(projectile.type())) {
        return projectile;
      }
    }
    return null;
  }

  private static FakeItem potion(String type, Id effect, int ticks, int amount) {
    FakeItem flask = FakeItem.of(type);
    flask.setAmount(amount);
    flask.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(EffectInstance.of(effect, ticks, 0))));
    return flask;
  }
}
