package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeAnimals;
import art.arcane.adapt.testkit.FakeLiving;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Masterworked Blindness: a mob your own Blindness splash reaches loses its target and does not take it back. */
class BrewingBlindnessMasterworkTest {
  private static final Id BLINDNESS = Id.minecraft("blindness");

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> brewing;
  private FakeAnimals animals;
  private HuntingMob husk;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    platform.host().effect(BLINDNESS, EffectCategory.HARMFUL, false);
    world = platform.world();
    player = platform.player("Brewer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillBrewing.class));
    profile = adapt.join(player);
    brewing = adapt.core().getAdaptServer().getSkillRegistry().getSkill("brewing");
    PlayerSkillLine line = profile.getData().getSkillLine("brewing");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    line.setAdaptation(blindness(), 1);
    animals = platform.host().animals();
    husk = world.add(new HuntingMob(new Loc(world, 4.5D, 61D, 0.5D)));
    animals.provoke(husk, player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aProvokedMobStaysOffItsTargetAfterTheMasterworkedSplash() {
    assertThat(SkillMasterworks.masterwork(profile.getData(), brewing)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);

    splashOwnBlindness();
    platform.scheduler().advance(2);
    animals.tickTargeting(husk);

    assertThat(husk.target()).isNull();
  }

  @Test
  void aProvokedMobKeepsItsTargetWithoutTheMasterwork() {
    splashOwnBlindness();
    platform.scheduler().advance(2);
    animals.tickTargeting(husk);

    assertThat(husk.target()).isSameAs(player);
  }

  private Adaptation<?> blindness() {
    return brewing.getAdaptations().stream().filter((Adaptation<?> adaptation) -> adaptation.getId().equals(BrewingBlindness.ID))
        .findFirst().orElseThrow();
  }

  private void splashOwnBlindness() {
    ItemRef potion = Potions.of(Potions.Type.SPLASH).addEffect(EffectInstance.of(BLINDNESS, 600, 0)).build();
    Brews.stamp(potion, player.uuid());
    FakeProjectile thrown = world.add(new FakeProjectile(potion.type(), husk.location()));
    thrown.setShooter(player);
    thrown.setItem(potion);
    Map<LivingRef, Double> affected = new LinkedHashMap<>();
    affected.put(husk, 1D);
    adapt.post(new PotionSplashEvent(thrown, potion, Brews.effects(potion), affected));
  }

  /** A hostile mob that records its target. */
  private static final class HuntingMob extends FakeLiving implements MobRef {
    private LivingRef target;

    HuntingMob(Loc at) {
      super(Id.minecraft("husk"), at);
      trait(EntityTrait.MONSTER);
      trait(EntityTrait.ENEMY);
    }

    @Override
    public LivingRef target() {
      return target;
    }

    @Override
    public void setTarget(LivingRef target) {
      this.target = target;
    }

    @Override
    public boolean isAware() {
      return true;
    }

    @Override
    public void setAware(boolean aware) {
    }

    @Override
    public boolean pathTo(Loc destination, double speed) {
      return false;
    }

    @Override
    public boolean hasPath() {
      return false;
    }

    @Override
    public void stopPathing() {
    }

    @Override
    public void lookAt(Loc target) {
    }

    @Override
    public boolean rangedAttack(LivingRef target) {
      return false;
    }

    @Override
    public boolean isPlayerCreated() {
      return false;
    }

    @Override
    public void setPlayerCreated(boolean created) {
    }

    @Override
    public int weatheringStage() {
      return 0;
    }

    @Override
    public boolean isWaxed() {
      return false;
    }

    @Override
    public void setWeathering(int stage, boolean waxed) {
    }

    @Override
    public CopperGolemState copperGolemState() {
      return null;
    }

    @Override
    public void setCopperGolemState(CopperGolemState state) {
    }

    @Override
    public void setBurnsInDaylight(boolean burns) {
    }

    @Override
    public MobGoalsRef goals() {
      return null;
    }
  }
}
