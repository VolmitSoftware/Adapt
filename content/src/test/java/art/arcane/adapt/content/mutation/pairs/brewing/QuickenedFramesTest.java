package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemWorkSpeed;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Brewing leading Golemancy, first ability: Quickened Frames turns your helpful splashes into golem boosts. */
class QuickenedFramesTest {
  private static final int WORK_TICKS = 1800;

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

  private QuickenedFrames ability(int level) {
    bench.ability("brewing", "golemancy", AbilitySlot.FIRST, level);
    return bench.handler("brewing", "golemancy", AbilitySlot.FIRST, QuickenedFrames.class);
  }

  private void splash(GolemHandle golem, Id effect, int ticks) {
    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, EffectInstance.of(effect, ticks, 0)),
        golem.entity().location(), golem.entity());
    bench.advance(2);
  }

  private static double work(GolemHandle golem) {
    return GolemWorkSpeed.intervalMultiplier(golem);
  }

  private static EntityDamageByEntityEvent hit(FakeMob attacker, art.arcane.adapt.platform.entity.LivingRef victim, double damage) {
    return new EntityDamageByEntityEvent(victim, attacker, attacker, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage,
        false, FinalDamage.IDENTITY);
  }

  @Test
  void hasteOnYourGolemTriplesItsWorkRateAtTheTopLevel() {
    QuickenedFrames frames = ability(3);
    GolemHandle golem = golems.golem(2.5D);

    splash(golem, BrewTestKit.HASTE, WORK_TICKS);

    assertThat(work(golem)).isCloseTo(1D / 3D, within(1.0E-9D));
    assertThat(QuickenedFrames.Boost.WORK.remaining(golem.entity())).isEqualTo(WORK_TICKS * 4);
    assertThat(frames).isNotNull();
  }

  @Test
  void theFirstLevelDoublesWorkAndAStrangersGolemIsLeftAlone() {
    ability(1);
    GolemHandle own = golems.golem(2.5D);
    GolemHandle stranger = golems.golem(java.util.UUID.randomUUID(), 3.5D);

    splash(own, BrewTestKit.SPEED, WORK_TICKS);
    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, EffectInstance.of(BrewTestKit.HASTE, WORK_TICKS, 0)),
        stranger.entity().location(), stranger.entity());
    bench.advance(2);

    assertThat(work(own)).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(work(stranger)).isEqualTo(1D);
  }

  @Test
  void aHarmfulPotionBoostsNothing() {
    ability(3);
    GolemHandle golem = golems.golem(2.5D);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH,
        EffectInstance.of(BrewTestKit.HASTE, WORK_TICKS, 0), EffectInstance.of(BrewTestKit.POISON, 900, 0)), golem.entity().location(), golem.entity());
    bench.advance(2);

    assertThat(work(golem)).isEqualTo(1D);
  }

  @Test
  void theBoostPausesWhenTheOwnerWalksPastTheReach() {
    QuickenedFrames frames = ability(3);
    GolemHandle golem = golems.golem(2.5D);
    splash(golem, BrewTestKit.HASTE, WORK_TICKS);
    int before = QuickenedFrames.Boost.WORK.remaining(golem.entity());

    bench.player.moveTo(new Loc(bench.world, 80D, SignatureBench.Y, 0.5D));
    frames.tick(bench.player);
    bench.advance(2);

    assertThat(QuickenedFrames.Boost.WORK.remaining(golem.entity())).isEqualTo(before);
    assertThat(work(golem)).isEqualTo(1D);

    bench.player.moveTo(new Loc(bench.world, 5D, SignatureBench.Y, 0.5D));
    frames.tick(bench.player);
    bench.advance(2);

    assertThat(QuickenedFrames.Boost.WORK.remaining(golem.entity())).isEqualTo(before - 20);
    assertThat(work(golem)).isCloseTo(1D / 3D, within(1.0E-9D));
  }

  @Test
  void theBoostPausesWhileTheOwnerIsOffline() {
    QuickenedFrames frames = ability(3);
    GolemHandle golem = golems.golem(2.5D);
    splash(golem, BrewTestKit.HASTE, WORK_TICKS);
    int before = QuickenedFrames.Boost.WORK.remaining(golem.entity());

    ((FakePlayer) bench.player).setOnline(false);
    frames.tick(bench.player);
    bench.advance(2);

    assertThat(QuickenedFrames.Boost.WORK.remaining(golem.entity())).isEqualTo(before);
    assertThat(work(golem)).isEqualTo(1D);
  }

  @Test
  void aFullRosterDropsTheBoostWithTheLeastTimeLeft() {
    ability(1);
    GolemHandle shortest = null;
    List<GolemHandle> roster = new java.util.ArrayList<>();
    for (int index = 0; index < 8; index++) {
      GolemHandle golem = golems.golem(1.5D + index * 0.5D);
      roster.add(golem);
      splash(golem, BrewTestKit.HASTE, index == 3 ? 100 : 1800);
      shortest = index == 3 ? golem : shortest;
    }
    GolemHandle ninth = golems.golem(7D);

    splash(ninth, BrewTestKit.HASTE, 1800);

    assertThat(work(ninth)).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(work(shortest)).isEqualTo(1D);
    assertThat(roster.stream().filter((GolemHandle golem) -> work(golem) < 1D).count()).isEqualTo(7L);
  }

  @Test
  void strengthAddsHalfDamageAgainstCreaturesButNothingAgainstPlayers() {
    ability(1);
    GolemHandle golem = golems.golem(2.5D);
    FakeMob zombie = FakeMob.at(bench.world, Id.minecraft("zombie"), 4D, SignatureBench.Y, 0.5D);
    splash(golem, BrewTestKit.STRENGTH, 1800);

    EntityDamageByEntityEvent creature = bench.adapt.post(hit(golems.body(golem), zombie, 10D));
    PlayerRef other = new FakePlayer("Other", new Loc(bench.world, 5D, SignatureBench.Y, 0.5D));
    EntityDamageByEntityEvent player = bench.adapt.post(hit(golems.body(golem), other, 10D));

    assertThat(creature.damage()).isCloseTo(15D, within(1.0E-9D));
    assertThat(player.damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void resistanceCutsTheDamageAGolemTakes() {
    ability(3);
    GolemHandle golem = golems.golem(2.5D);
    splash(golem, BrewTestKit.RESISTANCE, 1800);

    EntityDamageEvent hurt = bench.adapt.post(new EntityDamageEvent(golem.entity(), DamageCause.MAGIC, Id.minecraft("magic"), 10D,
        FinalDamage.IDENTITY));

    assertThat(hurt.damage()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void theBoostTimeIsKeptOnTheGolemAcrossARestart() {
    ability(3);
    GolemHandle golem = golems.golem(2.5D);
    splash(golem, BrewTestKit.HASTE, WORK_TICKS);
    int before = QuickenedFrames.Boost.WORK.remaining(golem.entity());

    bench.restart();

    assertThat(QuickenedFrames.Boost.WORK.remaining(golem.entity())).isEqualTo(before);
    assertThat(work(golem)).isCloseTo(1D / 3D, within(1.0E-9D));
  }

  @Test
  void theSplashSendsItsOwnCue() {
    ability(3);
    GolemHandle golem = golems.golem(2.5D);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.QUICKENED_FRAMES);

    splash(golem, BrewTestKit.HASTE, WORK_TICKS);

    assertThat(cues).isNotEmpty();
  }
}
