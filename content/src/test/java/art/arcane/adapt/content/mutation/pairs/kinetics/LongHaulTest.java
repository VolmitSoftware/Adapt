package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.KineticsSurfaceSkate;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Discovery, third ability: Long Haul. */
class LongHaulTest {
  private static final Id PLAINS = Id.minecraft("plains");

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "discovery", SkillDiscovery.class);
    k.ground("grass_block");
    k.bench.player.setSprinting(true);
    AdaptAttributeService.get().apply(k.bench.player, KineticsSurfaceSkate.ID.toString(), "slide",
        Attributes.FRICTION_MODIFIER, -0.5D, AttributeOperation.ADD_VALUE);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aSecondOfCalmSkatingBuildsTenPercent() {
    LongHaul ability = k.learn(AbilitySlot.THIRD, 1, LongHaul.class);

    skate(20);

    assertThat(speed(ability)).isCloseTo(0.1D, within(0.011D));
  }

  @Test
  void theSpeedStopsAtTheLevelCap() {
    LongHaul ability = k.learn(AbilitySlot.THIRD, 1, LongHaul.class);
    ability.getConfig().buildPerSecond = 2D;

    skate(40);
    assertThat(speed(ability)).isCloseTo(0.6D, within(1.0E-6D));

    k.bench.kit.learn("kinetics", "discovery", AbilitySlot.THIRD, 3);
    skate(40);
    assertThat(speed(ability)).isCloseTo(1.2D, within(1.0E-6D));
  }

  @Test
  void aBiomeTrailblazerHadNotLoggedBuildsTwiceAsFast() {
    LongHaul ability = k.learn(AbilitySlot.THIRD, 1, LongHaul.class);
    k.bench.player.setSprinting(false);
    move();
    k.bench.player.setSprinting(true);
    trailblazer();

    skate(20);

    assertThat(speed(ability)).isCloseTo(0.2D, within(0.021D));
  }

  @Test
  void aLoggedBiomeBuildsAtTheNormalRate() {
    LongHaul ability = k.learn(AbilitySlot.THIRD, 1, LongHaul.class);
    trailblazer();
    ability.getPlayer(k.bench.player).addStat("discovery.trailblazer.biome." + PLAINS, 1);

    skate(20);

    assertThat(speed(ability)).isCloseTo(0.1D, within(0.011D));
  }

  @Test
  void aHitResetsItAndNothingBuildsInCombat() {
    LongHaul ability = k.learn(AbilitySlot.THIRD, 1, LongHaul.class);
    skate(20);
    assertThat(modifier(ability)).isNotNull();

    FakeLiving zombie = k.zombie(1.5D, 0.5D);
    k.bench.adapt.post(new EntityDamageByEntityEvent(k.bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
    skate(20);

    assertThat(modifier(ability)).isNull();
  }

  @Test
  void sneakingStoppingOrGlidingResetsIt() {
    LongHaul ability = k.learn(AbilitySlot.THIRD, 1, LongHaul.class);
    skate(20);
    k.bench.player.setSneaking(true);
    move();
    assertThat(modifier(ability)).isNull();

    k.bench.player.setSneaking(false);
    skate(20);
    k.bench.player.setSprinting(false);
    move();
    assertThat(modifier(ability)).isNull();

    k.bench.player.setSprinting(true);
    skate(20);
    k.bench.player.setGliding(true);
    move();
    assertThat(modifier(ability)).isNull();
  }

  @Test
  void nothingBuildsWithoutTheSkate() {
    LongHaul ability = k.learn(AbilitySlot.THIRD, 1, LongHaul.class);
    AdaptAttributeService.get().remove(k.bench.player, KineticsSurfaceSkate.ID.toString(), "slide",
        Attributes.FRICTION_MODIFIER);
    ((AdaptationConfig) PairAbility.owned(KineticsSurfaceSkate.ID, KineticsSurfaceSkate.class).getConfig()).enabled = false;

    skate(20);

    assertThat(modifier(ability)).isNull();
  }

  @Test
  void theModifierIsRemovedOnQuit() {
    LongHaul ability = k.learn(AbilitySlot.THIRD, 1, LongHaul.class);
    skate(20);

    k.bench.adapt.post(new PlayerQuitEvent(k.bench.player));

    assertThat(modifier(ability)).isNull();
  }

  private void trailblazer() {
    k.bench.upgrade("discovery", ExplorersLuck.class, 1);
  }

  /** Skates for {@code ticks}, one move every five ticks. */
  private void skate(int ticks) {
    move();
    for (int step = 0; step < ticks; step += 5) {
      k.bench.advance(5);
      move();
    }
  }

  private void move() {
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(0.3D, 0D, 0D)));
  }

  private AttributeMod modifier(LongHaul ability) {
    return k.bench.player.modifier(Attributes.MOVEMENT_SPEED,
        AdaptAttributeService.get().modifierKey(ability.getId().toString(), LongHaul.SLOT));
  }

  private double speed(LongHaul ability) {
    AttributeMod mod = modifier(ability);
    assertThat(mod).isNotNull();
    return mod.amount();
  }
}
