package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Axes, third ability: Storm Hatchet makes a thrown axe hit like a thrown trident. */
class StormHatchetTest {
  private static final Id IRON_AXE = Id.minecraft("iron_axe");
  private static final double FAR = 6.5D;

  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillAxes.class, "axes");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void theThrownAxeTakesMaelstromsTridentBonus() {
    learn(1, 1);
    FakeLiving zombie = zombie(0D);
    double bonus = Maelstrom.tridentBonus(sea.bench.player);
    Worldsplitter splitter = (Worldsplitter) sea.bench.registry.getAdaptation(Worldsplitter.ID);
    double direct = AxeThrow.meleeBaseDamage(IRON_AXE) * splitter.getDamageMultiplier(1);
    dryOff();

    land(zombie);

    assertThat(bonus).isPositive();
    assertThat(zombie.damageTaken()).isGreaterThanOrEqualTo(direct * (1D + bonus) - 1.0E-6D);
  }

  @Test
  void theThrownAxeAdvancesStormStrikesCadenceAndStrikesInDryWeather() {
    learn(1, 1);
    FakeLiving zombie = zombie(0D);

    land(zombie);

    assertThat(sea.bench.world.lightningStrikes()).isNotEmpty();
    assertThat(SeaborneKit.wet(sea.bench.player)).isFalse();
  }

  @Test
  void sunderStacksAreSpentForBonusDamageAndGoAway() {
    learn(1, 3);
    FakeLiving zombie = zombie(0D);
    zombie.setAttributeBase(Attributes.ARMOR, 10D);
    sea.bench.kit.learn("seaborne", "axes", AbilitySlot.FIRST, 3);
    sea.tridentHit(sea.throwTrident(), zombie, 4D);
    sea.tridentHit(sea.throwTrident(), zombie, 4D);
    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(2D);
    double before = zombie.damageTaken();

    land(zombie);

    double spent = 4D * 3D;
    assertThat(zombie.damageTaken() - before).isGreaterThanOrEqualTo(spent - 1.0E-6D);
    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(10D);
    assertThat(BreachingTrident.spend(sea.bench.player, zombie).stacks()).isZero();
  }

  @Test
  void theTopLevelForksABoltToAtMostTwoOtherHostiles() {
    learn(3, 3);
    sea.bench.kit.learn("seaborne", "axes", AbilitySlot.FIRST, 3);
    FakeLiving target = zombie(0D);
    FakeLiving one = zombie(1.5D);
    FakeLiving two = zombie(-1.5D);
    FakeLiving three = zombie(2D);
    sea.tridentHit(sea.throwTrident(), target, 4D);
    sea.tridentHit(sea.throwTrident(), target, 4D);
    sea.tridentHit(sea.throwTrident(), target, 4D);
    sea.bench.advance(30);

    land(target);

    assertThat(bolts(one) + bolts(two) + bolts(three)).isEqualTo(2);
  }

  @Test
  void theForkNeedsTheTopLevelAndThreeStacks() {
    learn(2, 3);
    sea.bench.kit.learn("seaborne", "axes", AbilitySlot.FIRST, 3);
    FakeLiving target = zombie(0D);
    FakeLiving near = zombie(1.5D);
    sea.tridentHit(sea.throwTrident(), target, 4D);
    sea.tridentHit(sea.throwTrident(), target, 4D);
    sea.bench.advance(30);

    land(target);

    assertThat(bolts(near)).isZero();
    assertThat(bolts(target)).isPositive();
  }

  @Test
  void aDryThrowerStrikesNoPlayer() throws ReflectiveOperationException {
    learn(1, 1);
    strikePlayers(true);
    FakePlayer rival = sea.bench.platform.player("Rival", 0.5D, SignatureBench.Y, FAR);

    land(rival);
    sea.bench.advance(2);

    assertThat(sea.bench.world.lightningStrikes()).isEmpty();
    assertThat(rival.damageTaken()).isNotNegative();
  }

  @Test
  void aWetThrowerStrikesAPlayer() throws ReflectiveOperationException {
    learn(1, 1);
    strikePlayers(true);
    sea.rain();
    sea.bench.player.setInWater(true);
    FakePlayer rival = sea.bench.platform.player("Rival", 0.5D, SignatureBench.Y, FAR);

    land(rival);
    sea.bench.advance(2);

    assertThat(sea.bench.world.lightningStrikes()).isNotEmpty();
  }

  @Test
  void farmedMobsAndPetsAreNeverStruck() {
    learn(3, 1);
    FakeLiving farmed = zombie(0D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);

    land(farmed);

    assertThat(sea.bench.world.lightningStrikes()).isEmpty();
  }

  @Test
  void withoutTheAbilityTheAxeDoesNotStrike() {
    sea.mutateOnly();
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.bench.upgrade("axes", Worldsplitter.class, 1);
    FakeLiving zombie = zombie(0D);

    land(zombie);

    assertThat(sea.bench.world.lightningStrikes()).isEmpty();
  }

  private void learn(int level, int maelstrom) {
    sea.ability(AbilitySlot.THIRD, level, StormHatchet.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, maelstrom);
    sea.bench.upgrade("axes", Worldsplitter.class, 1);
  }

  private void dryOff() {
    sea.bench.world.weather(false, false);
  }

  private int bolts(LivingRef at) {
    return (int) sea.bench.world.lightningStrikes().stream()
        .filter((Vec3 strike) -> strike.distance(at.location().position()) < 0.5D).count();
  }

  private FakeLiving zombie(double x) {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(sea.bench.world, 0.5D + x, SignatureBench.Y, FAR));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.trait(EntityTrait.ZOMBIE);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    zombie.setHealth(20D);
    return sea.bench.world.add(zombie);
  }

  private ProjectileRef throwAxe() {
    sea.bench.player.holding(FakeItem.tool(IRON_AXE, 250));
    sea.bench.adapt.post(new PlayerInteractEvent(sea.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        sea.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    for (EntityRef entity : sea.bench.world.entities()) {
      if (entity instanceof ProjectileRef ball && ball.isValid() && sea.bench.player.uuid().equals(ball.shooterId())
          && !SeaborneKit.TRIDENT.equals(ball.type())) {
        return ball;
      }
    }
    throw new AssertionError("no axe left the hand");
  }

  private void land(LivingRef target) {
    ProjectileRef ball = throwAxe();
    ((FakeEntity) ball).moveTo(target.location().add(0D, 1D, 0D));
    sea.bench.adapt.post(new ProjectileHitEvent(ball, target, null, null));
  }

  private static void strikePlayers(boolean strike) throws ReflectiveOperationException {
    SeaborneStormStrike storm = SeaborneKit.storm();
    Object config = storm.getConfig();
    Field field = config.getClass().getDeclaredField("strikePlayers");
    field.setAccessible(true);
    field.setBoolean(config, strike);
  }
}
