package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Brewing leading Golemancy, third ability: Siege Flask marks what your harmful brew hits and sends your golems at it. */
class SiegeFlaskTest {
  private static final double Z = 0.5D;
  private static final double HIT = 10D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private BrewGolems golems;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillGolemancy.class));
    BrewTestKit.registries(bench.platform);
    golems = new BrewGolems(bench);
  }

  @AfterEach
  void stop() {
    golems.close();
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private SiegeFlask ability(int level) {
    bench.ability("brewing", "golemancy", AbilitySlot.THIRD, level);
    return bench.handler("brewing", "golemancy", AbilitySlot.THIRD, SiegeFlask.class);
  }

  private FakeLiving pillager(double x) {
    FakeLiving pillager = MutationKit.zombie(bench.world, x, SignatureBench.Y, Z);
    pillager.trait(EntityTrait.ENEMY);
    return pillager;
  }

  private void poison(LivingRef... hit) {
    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, EffectInstance.of(BrewTestKit.POISON, 600, 0)),
        bench.player.location(), hit);
    bench.advance(2);
  }

  private static EntityDamageByEntityEvent hit(FakeMob attacker, LivingRef victim) {
    return new EntityDamageByEntityEvent(victim, attacker, attacker, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), HIT,
        false, FinalDamage.IDENTITY);
  }

  @Test
  void aHarmfulSplashSendsEveryGolemInReachAtTheMarkedCreature() {
    ability(1);
    GolemHandle near = golems.golem(2.5D);
    GolemHandle other = golems.golem(-6.5D);
    GolemBrain nearBrain = golems.brain(near);
    GolemBrain otherBrain = golems.brain(other);
    FakeLiving target = pillager(10.5D);

    poison(target);

    verify(nearBrain, atLeastOnce()).command(any(), anyLong());
    verify(otherBrain, atLeastOnce()).command(any(), anyLong());
    ArgumentCaptor<LivingRef> sent = ArgumentCaptor.forClass(LivingRef.class);
    verify(nearBrain, atLeastOnce()).command(sent.capture(), anyLong());
    assertThat(sent.getValue().uuid()).isEqualTo(target.uuid());
  }

  @Test
  void theFirstLevelLeavesAGolemBeyondItsReachAlone() {
    ability(1);
    GolemHandle far = golems.golem(40.5D);
    GolemBrain brain = golems.brain(far);
    FakeLiving target = pillager(0.5D);

    poison(target);

    verify(brain, never()).command(any(), anyLong());
    assertThat(bench.adapt.post(hit(golems.body(far), target)).damage()).isCloseTo(HIT * 1.25D, within(1.0E-9D));
  }

  @Test
  void theTopLevelReachesFartherAndHitsHarder() {
    ability(3);
    GolemHandle far = golems.golem(40.5D);
    GolemBrain brain = golems.brain(far);
    FakeLiving target = pillager(0.5D);

    poison(target);

    verify(brain, atLeastOnce()).command(any(), anyLong());
    assertThat(bench.adapt.post(hit(golems.body(far), target)).damage()).isCloseTo(HIT * 1.5D, within(1.0E-9D));
  }

  @Test
  void aGolemHitsAMarkedCreatureHarderAndAnUnmarkedOneNormally() {
    ability(1);
    GolemHandle golem = golems.golem(2.5D);
    golems.brain(golem);
    FakeLiving marked = pillager(6.5D);
    FakeLiving unmarked = pillager(8.5D);
    poison(marked);

    EntityDamageByEntityEvent strong = bench.adapt.post(hit(golems.body(golem), marked));
    EntityDamageByEntityEvent plain = bench.adapt.post(hit(golems.body(golem), unmarked));

    assertThat(strong.damage()).isCloseTo(HIT * 1.25D, within(1.0E-9D));
    assertThat(plain.damage()).isCloseTo(HIT, within(1.0E-9D));
  }

  @Test
  void theOrderLastsAsLongAsTheMark() {
    SiegeFlask siege = ability(1);
    GolemHandle golem = golems.golem(2.5D);
    GolemBrain brain = golems.brain(golem);
    FakeLiving target = pillager(6.5D);
    long before = AdaptApi.clock().millis();

    poison(target);

    ArgumentCaptor<Long> until = ArgumentCaptor.forClass(Long.class);
    verify(brain, atLeastOnce()).command(any(), until.capture());
    assertThat(until.getValue() - before).isBetween(10_000L, 11_000L);
    assertThat(siege.marked(bench.player.uuid(), target.uuid())).isTrue();
  }

  @Test
  void aMarkEndsAndTheBonusGoesWithIt() {
    SiegeFlask siege = ability(1);
    siege.getConfig().markMillisByLevel = new long[]{1L, 1L, 1L};
    GolemHandle golem = golems.golem(2.5D);
    golems.brain(golem);
    FakeLiving target = pillager(6.5D);
    poison(target);

    long now = AdaptApi.clock().millis();
    while (AdaptApi.clock().millis() <= now + 2L) {
      Thread.onSpinWait();
    }
    bench.advance(25);

    assertThat(siege.marked(bench.player.uuid(), target.uuid())).isFalse();
    assertThat(bench.adapt.post(hit(golems.body(golem), target)).damage()).isCloseTo(HIT, within(1.0E-9D));
  }

  @Test
  void aMarkedPlayerGetsNoBonusDamage() {
    ability(3);
    GolemHandle golem = golems.golem(2.5D);
    golems.brain(golem);
    PlayerRef other = new FakePlayer("Other", new Loc(bench.world, 6.5D, SignatureBench.Y, Z));
    poison(other);

    EntityDamageByEntityEvent strike = bench.adapt.post(hit(golems.body(golem), other));

    assertThat(strike.damage()).isCloseTo(HIT, within(1.0E-9D));
  }

  @Test
  void whereProtectionForbidsHurtingAPlayerNothingIsMarkedOrSent() {
    SiegeFlask siege = ability(3);
    GolemHandle golem = golems.golem(2.5D);
    GolemBrain brain = golems.brain(golem);
    PlayerRef other = new FakePlayer("Other", new Loc(bench.world, 6.5D, SignatureBench.Y, Z));

    BrewTestKit.withoutPvp(() -> poison(other));

    verify(brain, never()).command(any(), anyLong());
    assertThat(siege.marked(bench.player.uuid(), other.uuid())).isFalse();
  }

  @Test
  void yourOwnPetIsNeverMarked() {
    SiegeFlask siege = ability(3);
    GolemHandle golem = golems.golem(2.5D);
    GolemBrain brain = golems.brain(golem);
    FakeLiving wolf = BrewTestKit.pet(bench, 6.5D);

    poison(wolf);

    verify(brain, never()).command(any(), anyLong());
    assertThat(siege.marked(bench.player.uuid(), wolf.uuid())).isFalse();
  }

  @Test
  void aHelpfulSplashMarksNothing() {
    SiegeFlask siege = ability(3);
    GolemHandle golem = golems.golem(2.5D);
    GolemBrain brain = golems.brain(golem);
    FakeLiving target = pillager(6.5D);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, EffectInstance.of(BrewTestKit.SPEED, 600, 0)),
        bench.player.location(), target);
    bench.advance(2);

    verify(brain, never()).command(any(), anyLong());
    assertThat(siege.marked(bench.player.uuid(), target.uuid())).isFalse();
  }

  @Test
  void aStrangersGolemIsNotOrdered() {
    ability(3);
    GolemHandle stranger = golems.golem(java.util.UUID.randomUUID(), 2.5D);
    GolemBrain brain = golems.brain(stranger);
    FakeLiving target = pillager(6.5D);

    poison(target);

    verify(brain, never()).command(any(), anyLong());
  }

  @Test
  void theMarkAndTheOrderSendTheirOwnCue() {
    ability(1);
    GolemHandle golem = golems.golem(2.5D);
    golems.brain(golem);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.SIEGE_FLASK);

    poison(pillager(6.5D));

    assertThat(cues).hasSizeGreaterThanOrEqualTo(2);
  }
}
