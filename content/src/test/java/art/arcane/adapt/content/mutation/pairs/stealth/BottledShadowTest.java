package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static art.arcane.adapt.content.mutation.pairs.stealth.StealthBrewKit.INVISIBILITY;
import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Brewing, second ability: Bottled Shadow turns a drunk Invisibility into Deep Veil. */
class BottledShadowTest {
  private static final int LONG_POTION = 6_000;

  @TempDir
  Path data;

  private SignatureBench bench;
  private StealthBrewKit kit;
  private BottledShadow shadow;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillBrewing.class));
    kit = new StealthBrewKit(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void deepVeilLastsThePotionsLengthUpToTheLevelsCap() {
    learn(1);
    drink(600);
    assertThat(shadow.deep(bench.player)).isTrue();
    kit.pass(500);
    assertThat(shadow.deep(bench.player)).as("potion has 30 s left of 600 ticks").isTrue();
    bench.player.addEffect(EffectInstance.of(INVISIBILITY, LONG_POTION, 0));
    kit.pass(100);
    assertThat(shadow.deep(bench.player)).as("past the 600 tick potion").isFalse();
  }

  @Test
  void aLongPotionIsCappedAtSixtySecondsAtLevelOneAndAMinuteMoreAtLevelTwo() {
    learn(1);
    drink(LONG_POTION);
    kit.pass(1_150);
    assertThat(shadow.deep(bench.player)).isTrue();
    kit.pass(100);
    assertThat(shadow.deep(bench.player)).isFalse();
    bench.close();
    start();
    learn(2);
    drink(LONG_POTION);
    kit.pass(1_250);
    assertThat(shadow.deep(bench.player)).as("past 60 s at level 2").isTrue();
    kit.pass(1_250);
    assertThat(shadow.deep(bench.player)).as("past 120 s at level 2").isFalse();
  }

  @Test
  void creaturesCountYouHiddenAtARunButNoticeYouFromTwoBlocks() {
    learn(1);
    drink(LONG_POTION);
    bench.player.setSprinting(true);
    StealthPairMob far = PairTests.watcher(bench, 6D);
    StealthPairMob close = PairTests.watcher(bench, 1.5D);

    assertThat(StealthKit.unseenBy(bench.player, far)).isTrue();
    assertThat(StealthKit.unseenBy(bench.player, close)).isFalse();
  }

  @Test
  void mobsAfterYouLoseYouAsYouDrinkAndCannotPickYouAgain() {
    learn(1);
    StealthPairMob far = PairTests.watcher(bench, 6D);
    StealthPairMob close = PairTests.watcher(bench, 1.5D);
    far.setTarget(bench.player);
    close.setTarget(bench.player);

    drink(LONG_POTION);
    bench.advance(1);

    assertThat(far.target()).isNull();
    assertThat(close.target()).as("within notice range").isSameAs(bench.player);
    assertThat(PairTests.target(bench, far, bench.player).isCancelled()).isTrue();
  }

  @Test
  void aPlayerStillSeesTheVanillaInvisibilityAndCountsYouHidden() {
    learn(1);
    drink(LONG_POTION);
    FakePlayer other = bench.platform.player("Other", 1D, SignatureBench.Y, 0.5D);

    assertThat(StealthKit.unseenBy(bench.player, other)).isTrue();
    assertThat(bench.player.hasEffect(INVISIBILITY)).as("the potion's own effect and particles stay").isTrue();
  }

  @Test
  void anAttackShowsYouForOneSecondThenTheVeilReturns() {
    learn(1);
    drink(LONG_POTION);
    StealthPairMob watcher = PairTests.watcher(bench, 6D);
    StealthPairMob victim = PairTests.mob(bench);
    assertThat(StealthKit.unseenBy(bench.player, watcher)).isTrue();

    bench.kit.hit(bench.player, victim, 1D, false);

    assertThat(StealthKit.unseenBy(bench.player, watcher)).as("just struck").isFalse();
    kit.pass(10);
    assertThat(StealthKit.unseenBy(bench.player, watcher)).as("half a second on").isFalse();
    kit.pass(15);
    assertThat(StealthKit.unseenBy(bench.player, watcher)).as("past a second").isTrue();
  }

  @Test
  void aHitOnYouEndsItAndTheCooldownRunsFromThatMoment() {
    learn(1);
    drink(LONG_POTION);

    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 3D,
        FinalDamage.IDENTITY));

    assertThat(shadow.deep(bench.player)).isFalse();
    kit.pass(3_000);
    drink(LONG_POTION);
    assertThat(shadow.deep(bench.player)).as("a minute after, inside the 180 s wait").isFalse();
    assertThat(bench.player.hasEffect(INVISIBILITY)).as("vanilla Invisibility only").isTrue();
    kit.pass(600);
    drink(LONG_POTION);
    assertThat(shadow.deep(bench.player)).as("180 s after it ended").isTrue();
  }

  @Test
  void theCooldownStartsWhenDeepVeilEndsNotWhenYouDrink() {
    learn(1);
    drink(LONG_POTION);
    kit.pass(1_300);
    assertThat(shadow.deep(bench.player)).isFalse();
    kit.pass(2_500);
    drink(LONG_POTION);
    assertThat(shadow.deep(bench.player)).as("190 s after the drink, 130 s after the end").isFalse();
    kit.pass(999);
    drink(LONG_POTION);
    assertThat(shadow.deep(bench.player)).as("one tick before the cooldown ends").isFalse();
    kit.pass(1);
    drink(LONG_POTION);
    assertThat(shadow.deep(bench.player)).as("exactly 180 s after natural expiry").isTrue();
  }

  @Test
  void milkingOrLosingInvisibilityEndsIt() {
    learn(1);
    drink(LONG_POTION);

    bench.player.removeEffect(INVISIBILITY);
    bench.adapt.post(new EntityPotionEffectEvent(bench.player, INVISIBILITY, EffectInstance.of(INVISIBILITY, 100, 0),
        null, EntityPotionEffectEvent.Action.CLEARED, EntityPotionEffectEvent.Cause.MILK));

    assertThat(shadow.deep(bench.player)).isFalse();
  }

  @Test
  void armorOnYourBodyDoesNotLetACreatureSeeYouFromBeyondTwoBlocks() {
    learn(3);
    bench.player.setEquipment(art.arcane.adapt.platform.entity.EquipmentSlot.CHEST,
        bench.platform.host().items().create(Id.minecraft("diamond_chestplate")));
    drink(LONG_POTION);

    assertThat(StealthKit.unseenBy(bench.player, PairTests.watcher(bench, 3D))).isTrue();
  }

  @Test
  void anInvisibilityEffectThatWasNotDrunkGivesNoDeepVeil() {
    learn(1);
    bench.player.addEffect(EffectInstance.of(INVISIBILITY, LONG_POTION, 0));

    assertThat(shadow.deep(bench.player)).isFalse();
  }

  @Test
  void aPlayerWithoutTheMutationGetsOnlyTheVanillaPotion() {
    learn(1);
    FakePlayer other = bench.platform.player("Other", 5D, SignatureBench.Y, 0.5D);
    ItemRef potion = kit.potion("potion", EffectInstance.of(INVISIBILITY, LONG_POTION, 0));

    bench.adapt.post(new PlayerItemConsumeEvent(other, potion, Hand.MAIN_HAND, null));
    other.addEffect(EffectInstance.of(INVISIBILITY, LONG_POTION, 0));

    assertThat(shadow.deep(other)).isFalse();
  }

  private void learn(int level) {
    bench.ability("stealth", "brewing", AbilitySlot.SECOND, level);
    shadow = bench.handler("stealth", "brewing", AbilitySlot.SECOND, BottledShadow.class);
  }

  /** The bench player drinks a potion of Invisibility of {@code ticks} and gets its effect. */
  private void drink(int ticks) {
    PlayerRef player = bench.player;
    ItemRef potion = kit.potion("potion", EffectInstance.of(INVISIBILITY, ticks, 0));
    bench.adapt.post(new PlayerItemConsumeEvent(player, potion, Hand.MAIN_HAND, null));
    player.addEffect(EffectInstance.of(INVISIBILITY, ticks, 0));
  }
}
