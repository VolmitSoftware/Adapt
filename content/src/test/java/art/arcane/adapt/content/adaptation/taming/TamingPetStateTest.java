package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeFields;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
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

/** Pet state the taming adaptations hold survives owners leaving, unlearning and the world unloading. */
class TamingPetStateTest {
  private static final Id LEAD = Id.minecraft("lead");
  private static final Id DIAMOND = Id.minecraft("diamond");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    for (int x = -4; x <= 30; x++) {
      for (int z = -4; z <= 4; z++) {
        platform.world().set(x, 60, z, "stone");
      }
    }
    player = platform.player("Keeper", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTaming.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aHealthBoostGivesBackTheHealthItCutWhenItReturns() {
    TameAttributeBoost boost = healthBoost();
    FakeLiving wolf = boostedPet();
    boost.update(wolf, 1, 2D);
    wolf.setHealth(60D);

    boost.update(wolf, 0, 0D);
    assertThat(wolf.health()).isEqualTo(20D);
    wolf.setHealth(15D);
    boost.update(wolf, 1, 2D);

    assertThat(wolf.health()).isCloseTo(55D, within(1.0E-9D));
  }

  @Test
  void aHealthBoostTakenOffForAnUnloadComesBackWithTheNextBoost() {
    FakeLiving wolf = boostedPet();
    healthBoost().update(wolf, 1, 2D);
    wolf.setHealth(60D);

    healthBoost().remove(wolf);
    healthBoost().update(wolf, 1, 2D);

    assertThat(wolf.health()).isCloseTo(60D, within(1.0E-9D));
  }

  @Test
  void beastRecallFindsTheOwnersPetBehindAHerdOfWildOnes() {
    learn(TamingBeastRecall.class, 3);
    for (int i = 0; i < 40; i++) {
      FakeLiving wild = platform.world().add(new FakeLiving(Id.minecraft("cat"), new Loc(platform.world(), 4.5D, 61D, 0.5D)));
      wild.trait(EntityTrait.TAMEABLE);
    }
    FakeLiving wolf = pet(25.5D);

    PlayerInteractEvent click = whistle();
    platform.scheduler().advance(5);

    assertThat(click.useItem()).isEqualTo(UseResult.DENY);
    assertThat(wolf.location().distance(player.location())).isLessThan(4D);
  }

  @Test
  void beastRecallLetsTheClickPassWhenNoPetOfTheOwnerCanCome() {
    learn(TamingBeastRecall.class, 3);
    FakeLiving wild = platform.world().add(new FakeLiving(Id.minecraft("cat"), new Loc(platform.world(), 10.5D, 61D, 0.5D)));
    wild.trait(EntityTrait.TAMEABLE);
    pet(1.5D);

    PlayerInteractEvent click = whistle();
    platform.scheduler().advance(5);

    assertThat(click.useItem()).isNotEqualTo(UseResult.DENY);
    assertThat(player.hasCooldown(LEAD)).isFalse();
  }

  @Test
  void unlearningPackLeaderAuraClosesItsRing() {
    try (FakeFields fields = FakeFields.install()) {
      TamingPackLeaderAura aura = learn(TamingPackLeaderAura.class, 3);
      aura.onTick();
      platform.scheduler().advance(2);
      assertThat(fields.active()).hasSize(1);

      profile.getData().getSkillLine("taming").setAdaptation(aura, 0);

      assertThat(fields.active()).isEmpty();
    }
  }

  @Test
  void aStackCarriedThroughAnUnloadIsDroppedWhenTheWolfLoadsAgain() {
    TamingFetch fetch = learn(TamingFetch.class, 5);
    FetchWolf wolf = platform.world().add(new FetchWolf(new Loc(platform.world(), 2.5D, 61D, 0.5D)));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(player.uuid());
    platform.host().track(wolf);
    ItemRef diamonds = platform.items().create(DIAMOND, 5);
    platform.world().dropItem(new Vec3(6.5D, 61D, 0.5D), diamonds);

    for (int pass = 0; pass < 200 && diamondsOnGround() > 0; pass++) {
      fetch.onTick();
      platform.scheduler().advance(8);
    }
    assertThat(diamondsOnGround()).isZero();

    ChunkPos chunk = new ChunkPos(0, 0);
    adapt.post(new ChunkEntitiesEvent(platform.world(), chunk, ChunkEntitiesEvent.Phase.UNLOAD, List.<EntityRef>of(wolf)));
    adapt.post(new ChunkEntitiesEvent(platform.world(), chunk, ChunkEntitiesEvent.Phase.LOAD, List.<EntityRef>of(wolf)));
    platform.scheduler().advance(40);

    assertThat(diamondsOnGround()).isEqualTo(5);
  }

  private int diamondsOnGround() {
    int count = 0;
    for (FakeItemEntity item : platform.world().items()) {
      if (item.isValid() && DIAMOND.equals(item.item().type())) {
        count += item.item().amount();
      }
    }
    return count;
  }

  private PlayerInteractEvent whistle() {
    ItemRef lead = platform.items().create(LEAD, 1);
    player.holding(lead);
    player.setSneaking(true);
    return adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, lead, null, null,
        null, UseResult.DENY, UseResult.DEFAULT));
  }

  private static TameAttributeBoost healthBoost() {
    return new TameAttributeBoost(Id.of("adapt", "tame-health-boost"), Attributes.MAX_HEALTH, (LivingRef applied) -> {
    });
  }

  /** A pet whose maximum health follows its max health attribute, as on a real server. */
  private FakeLiving boostedPet() {
    FakeLiving wolf = platform.world().add(new FakeLiving(Id.minecraft("wolf"), new Loc(platform.world(), 2.5D, 61D, 0.5D)) {
      @Override
      public double maxHealth() {
        return attributeValue(Attributes.MAX_HEALTH);
      }
    });
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(player.uuid());
    wolf.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    wolf.setHealth(20D);
    return wolf;
  }

  private FakeLiving pet(double x) {
    FakeLiving wolf = platform.world().add(new FakeLiving(Id.minecraft("wolf"), new Loc(platform.world(), x, 61D, 0.5D)));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(player.uuid());
    wolf.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    wolf.setHealth(20D);
    platform.host().track(wolf);
    return wolf;
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("taming");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("taming").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new IllegalStateException(type.getSimpleName() + " is not registered");
  }

  /** A wolf that reaches the drop at once but never makes it home, so a fetch stays mid-carry. */
  private static final class FetchWolf extends FakeLiving implements MobRef {
    private Loc pathedTo;

    private FetchWolf(Loc at) {
      super(Id.minecraft("wolf"), at);
      setAttributeBase(Attributes.MAX_HEALTH, 20D);
      setHealth(20D);
    }

    @Override
    public LivingRef target() {
      return null;
    }

    @Override
    public void setTarget(LivingRef target) {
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
      if (pathedTo == null) {
        moveTo(destination);
      }
      pathedTo = destination;
      return true;
    }

    @Override
    public boolean hasPath() {
      return pathedTo != null;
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
      return CopperGolemState.IDLE;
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
