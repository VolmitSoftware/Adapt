package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.architect.BrickbatHits;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Architect, second ability: Knockout Brick dazes a creature a Brickbat block catches unaware. */
class KnockoutBrickTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;
  private KnockoutBrick knockout;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillArchitect.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anUnawareCreatureIsDazedForTwoSecondsAtLevelOne() {
    learn(1);
    LivingRef zombie = zombie(6.5D);

    throwAt(zombie);

    assertThat(Roots.dazed(zombie)).isTrue();
    assertThat(((FakeMob) zombie).isAware()).isFalse();
    assertThat(zombie.effect(BLINDNESS).durationTicks()).isEqualTo(40);
    pass(41);
    assertThat(Roots.dazed(zombie)).isFalse();
    assertThat(((FakeMob) zombie).isAware()).isTrue();
  }

  @Test
  void theDazeOpensTheCreatureForDeathMarkAndShowsItsCue() {
    learn(1);
    bench.upgrade("stealth", DeathMark.class, 1);
    List<AdaptEffectEvent> knocks = StealthCueLog.cues(bench, "knockout_brick");
    List<AdaptEffectEvent> sigils = StealthCueLog.cues(bench, "death_mark_sigil");

    throwAt(zombie(6.5D));

    assertThat(knocks).hasSize(1);
    assertThat(sigils).isNotEmpty();
  }

  @Test
  void levelThreeDazesForFourSeconds() {
    learn(3);
    LivingRef zombie = zombie(6.5D);

    throwAt(zombie);

    assertThat(zombie.effect(BLINDNESS).durationTicks()).isEqualTo(80);
    pass(60);
    assertThat(Roots.dazed(zombie)).isTrue();
  }

  @Test
  void aCreatureAfterYouIsHitNormally() {
    learn(1);
    LivingRef zombie = zombie(6.5D);
    ((FakeMob) zombie).setTarget(bench.player);

    throwAt(zombie);

    assertThat(Roots.dazed(zombie)).isFalse();
  }

  @Test
  void aDazedBlindedCreatureDoesNotCountAsUnaware() {
    learn(1);
    LivingRef zombie = zombie(6.5D);
    throwAt(zombie);

    assertThat(zombie.effect(BLINDNESS)).isNotNull();
    assertThat(knockout.unaware(bench.player, zombie)).isFalse();
  }

  @Test
  void theSameCreatureCannotBeDazedAgainForTwelveSecondsAfterTheDazeEnds() {
    learn(1);
    LivingRef zombie = zombie(6.5D);
    throwAt(zombie);
    pass(41);
    FakePlayer other = bench.platform.player("Other", 0.5D, SignatureBench.Y, 0.5D);
    other.addEffect(EffectInstance.of(Id.minecraft("invisibility"), 6000, 0));

    assertThat(knockout.unaware(other, zombie)).as("immune after the daze").isFalse();
    assertThat(knockout.unaware(other, zombie(-6.5D))).as("a fresh creature").isTrue();
    clock.advance(11_000L);
    assertThat(knockout.unaware(other, zombie)).as("still immune").isFalse();
    clock.advance(1_100L);
    assertThat(knockout.unaware(other, zombie)).as("immunity over").isTrue();
  }

  @Test
  void theBlockDropsOnceWhereItLands() {
    learn(1);
    LivingRef zombie = zombie(6.5D);

    throwAt(zombie);

    assertThat(drops(STONE)).isEqualTo(1);
  }

  @Test
  void playersAreSlowedForOneSecondOnly() {
    learn(2);
    FakePlayer foe = bench.platform.player("Foe", 6.5D, SignatureBench.Y, 0.5D);
    BrickbatHits.Throw hit = new BrickbatHits.Throw(bench.player, STONE, foe, foe.location(), foe);

    knockout.landing(hit);
    knockout.struck(bench.player, foe);

    EffectInstance slow = foe.effect(SLOWNESS);
    assertThat(slow).isNotNull();
    assertThat(slow.durationTicks()).isEqualTo(20);
    assertThat(slow.amplifier()).isEqualTo(1);
    assertThat(foe.effect(BLINDNESS)).isNull();
    assertThat(Roots.dazed(foe)).isFalse();
  }

  @Test
  void aSecondThrowWithinFourSecondsHitsNormally() {
    learn(1);
    throwAt(zombie(6.5D));
    LivingRef second = zombie(-6.5D);

    throwAt(second);

    assertThat(Roots.dazed(second)).isFalse();
    assertThat(bench.ready(knockout)).isFalse();
  }

  @Test
  void withoutTheAbilityABrickbatHitDazesNothing() {
    bench.kit.mutate("stealth", "architect");
    brickbat();
    PairTests.unseen(bench);
    LivingRef zombie = zombie(6.5D);

    throwAt(zombie);

    assertThat(Roots.dazed(zombie)).isFalse();
  }

  private void learn(int level) {
    bench.ability("stealth", "architect", AbilitySlot.SECOND, level);
    knockout = bench.handler("stealth", "architect", AbilitySlot.SECOND, KnockoutBrick.class);
    assertThat(knockout).isNotNull();
    brickbat();
    PairTests.unseen(bench);
  }

  private void brickbat() {
    for (Adaptation<?> adaptation : bench.registry.getSkill("architect").getAdaptations()) {
      if (adaptation instanceof ArchitectBrickbat found) {
        bench.profile.getData().getSkillLine("architect").setAdaptation(found, 3);
      }
    }
  }

  private void pass(int ticks) {
    clock.advance(ticks * 50L);
    bench.advance(ticks);
  }

  private LivingRef zombie(double x) {
    StruckMob zombie = new StruckMob(bench, new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    bench.world.add(zombie);
    bench.platform.host().track(zombie);
    return zombie;
  }

  /** One spent brick from the inventory at {@code target}, landed. */
  private void throwAt(LivingRef target) {
    bench.player.inventory().addItem(FakeItem.of("stone"));
    assertThat(ArchitectBrickbat.launch(bench.player, FakeItem.of("stone"), target, 1D, true)).isTrue();
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof ProjectileRef ball && SNOWBALL.equals(ball.type()) && ball.isValid()) {
        bench.adapt.post(new ProjectileHitEvent(ball, target, null, null));
      }
    }
    bench.advance(1);
  }

  private int drops(Id type) {
    int count = 0;
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof ItemEntityRef drop && drop.isValid() && drop.item() != null
          && type.equals(drop.item().type())) {
        count += drop.item().amount();
      }
    }
    return count;
  }

  /** A wall clock that only moves when told to. */
  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }

  /** A mob that, like a server, posts the damage event of a player's hit through Adapt before taking it. */
  private static final class StruckMob extends FakeMob {
    private final SignatureBench bench;

    private StruckMob(SignatureBench bench, Loc at) {
      super(Id.minecraft("zombie"), at);
      this.bench = bench;
    }

    @Override
    public void damage(double amount, EntityRef source) {
      if (!(source instanceof PlayerRef)) {
        super.damage(amount, source);
        return;
      }
      EntityDamageByEntityEvent event = bench.adapt.post(new EntityDamageByEntityEvent(this, source, source,
          DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), amount, false, FinalDamage.IDENTITY));
      if (!event.isCancelled()) {
        super.damage(event.damage(), source);
      }
    }
  }
}
