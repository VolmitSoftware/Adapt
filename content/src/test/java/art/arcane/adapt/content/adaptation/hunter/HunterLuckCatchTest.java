package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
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
import static org.assertj.core.api.Assertions.within;

class HunterLuckCatchTest {
  private static final int CASTS = 20;

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> hunter;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Angler", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillHunter.class));
    profile = adapt.join(player);
    hunter = adapt.core().getAdaptServer().getSkillRegistry().getSkill("hunter");
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void luckOnlyEverRaisesTheTreasureShare() {
    assertThat(HunterLuck.treasureChance(0D)).isCloseTo(0.05D, within(1.0E-9D));
    assertThat(HunterLuck.treasureChance(6D)).isCloseTo(17D / 96D, within(1.0E-9D));
    assertThat(HunterLuck.luckShare(6D, 6D)).isCloseTo(1D - (0.05D / (17D / 96D)), within(1.0E-9D));
    assertThat(HunterLuck.luckShare(0D, 0D)).isZero();
  }

  @Test
  void onlyTreasurePoolCatchesCount() {
    assertThat(HunterLuck.treasure(FakeItem.of("name_tag"))).isTrue();
    assertThat(HunterLuck.treasure(FakeItem.of("enchanted_book"))).isTrue();
    assertThat(HunterLuck.treasure(FakeItem.of("fishing_rod").enchant("lure", 1))).isTrue();
    assertThat(HunterLuck.treasure(FakeItem.of("fishing_rod"))).isFalse();
    assertThat(HunterLuck.treasure(FakeItem.of("cod"))).isFalse();
    assertThat(HunterLuck.treasure(FakeItem.of("leather_boots"))).isFalse();
  }

  @Test
  void aTreasureCatchWhileLuckyIsCreditedToHuntersLuck() {
    learn(HunterLuck.class, 5);
    struck();

    for (int cast = 0; cast < CASTS; cast++) {
      reel(FakeItem.of("name_tag"));
    }

    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Hunter's Luck turned up"));
    assertThat(player.heardSounds()).contains(Id.minecraft("entity.fox.sniff"));
  }

  @Test
  void aFishCatchWhileLuckyIsNeverCredited() {
    learn(HunterLuck.class, 5);
    struck();

    for (int cast = 0; cast < CASTS; cast++) {
      reel(FakeItem.of("cod"));
    }

    assertThat(player.actionBars()).noneSatisfy((String bar) -> assertThat(bar).contains("Hunter's Luck"));
  }

  @Test
  void aTreasureCatchWithoutTheLuckBuffIsNeverCredited() {
    learn(HunterLuck.class, 5);

    for (int cast = 0; cast < CASTS; cast++) {
      reel(FakeItem.of("name_tag"));
    }

    assertThat(player.actionBars()).noneSatisfy((String bar) -> assertThat(bar).contains("Hunter's Luck"));
  }

  private void struck() {
    adapt.post(new EntityDamageEvent(player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 1D, FinalDamage.IDENTITY));
    assertThat(player.modifiers(Attributes.LUCK)).isNotEmpty();
  }

  private void reel(ItemRef catchItem) {
    FakeItemEntity caught = world.add(new FakeItemEntity(new Loc(world, 4.5D, 61D, 0.5D), catchItem));
    FakeProjectile hook = world.add(new FakeProjectile(Id.minecraft("fishing_bobber"), new Loc(world, 4.5D, 60.5D, 0.5D)));
    adapt.post(new PlayerFishEvent(player, caught, hook, PlayerFishEvent.State.CAUGHT_FISH, 3));
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = hunter.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("hunter").setAdaptation(adaptation, level);
    return adaptation;
  }
}
