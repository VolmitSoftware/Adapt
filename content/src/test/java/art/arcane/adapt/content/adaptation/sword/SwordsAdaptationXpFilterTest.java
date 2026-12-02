package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.testkit.XpPaid;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A base adaptation pays no XP for a victim its skill's own combat XP refuses. */
class SwordsAdaptationXpFilterTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SwordsDualWield dualWield;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Duelist", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    player.inventory().setOffHand(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class));
    profile = adapt.join(player);
    dualWield = (SwordsDualWield) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(SwordsDualWield.ID);
    profile.getData().getSkillLine("swords").setAdaptation(dualWield, 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aNaturalMobPays() {
    hit(mob("zombie", EntityTrait.MONSTER));

    assertThat(XpPaid.by(profile, dualWield)).isPositive();
  }

  @Test
  void aSpawnerMobPaysNothing() {
    FakeLiving zombie = mob("zombie", EntityTrait.MONSTER);
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);

    EntityDamageByEntityEvent event = hit(zombie);

    assertThat(event.damage()).isGreaterThan(4D);
    assertThat(XpPaid.by(profile, dualWield)).isZero();
  }

  @Test
  void anArmorStandPaysNothing() {
    hit(mob("armor_stand", EntityTrait.ARMOR_STAND));

    assertThat(XpPaid.by(profile, dualWield)).isZero();
  }

  private FakeLiving mob(String type, EntityTrait trait) {
    FakeLiving mob = new FakeLiving(Id.minecraft(type), new Loc(platform.world(), 2.5D, 61D, 0.5D));
    mob.trait(trait);
    platform.world().add(mob);
    platform.host().track(mob);
    return mob;
  }

  private EntityDamageByEntityEvent hit(FakeLiving target) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 4D, false, FinalDamage.IDENTITY));
  }
}
