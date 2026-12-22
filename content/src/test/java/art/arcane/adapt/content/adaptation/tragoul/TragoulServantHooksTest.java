package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.minion.ServantPack;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.spy;

/** The hooks on Skeletal Servant, its lifetime and its rise that pairs call, on servants tracked by the real pack. */
class TragoulServantHooksTest {
  private static final Id TEST = Id.adapt("test/servant_hooks");
  private static final DataKey<String> OWNER = DataKey.adapt("tragoul_servant_owner", DataCodecs.STRING);

  @TempDir
  Path data;

  private SignatureBench bench;
  private TragoulSkeletalServant pack;
  private FakeWorld spawning;
  private final List<Subscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class));
    bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    pack = PairAbility.owned(TragoulSkeletalServant.ID, TragoulSkeletalServant.class);
    bench.profile.getData().getSkillLine("tragoul").setAdaptation(pack, 1);
    spawning = spy(bench.world);
    doAnswer((org.mockito.invocation.InvocationOnMock invocation) -> {
      ServantTestRaise.ServantTestMob servant = new ServantTestRaise.ServantTestMob(invocation.getArgument(0),
          invocation.getArgument(1));
      invocation.<Consumer<EntityRef>>getArgument(2).accept(servant);
      return bench.world.add(servant);
    }).when(spawning).spawn(any(Id.class), any(Loc.class), any());
  }

  @AfterEach
  void stop() {
    for (Subscription subscription : subscriptions) {
      subscription.cancel();
    }
    bench.close();
  }

  @Test
  void aFormChoosesTheBodyAndLoadoutAndTheBodyIsStillAServant() {
    List<MobRef> loaded = new ArrayList<>();
    subscriptions.add(TragoulSkeletalServant.form(TEST, (PlayerRef owner) ->
        new TragoulSkeletalServant.ServantForm(Id.minecraft("wolf"), loaded::add)));

    MobRef servant = pack.raise(bench.player, spot(), 1, 200);

    assertThat(servant).isNotNull();
    assertThat(servant.type()).isEqualTo(Id.minecraft("wolf"));
    assertThat(loaded).containsExactly(servant);
    assertThat(TragoulSkeletalServant.isServant(servant)).isTrue();
    assertThat(TragoulSkeletalServant.getServantOwnerId(servant)).isEqualTo(bench.player.uuid());
    assertThat(pack.servants(bench.player.uuid())).containsExactly(servant);
  }

  @Test
  void listenersHearAServantRiseAndEnd() {
    List<MobRef> raised = new ArrayList<>();
    List<UUID> ended = new ArrayList<>();
    subscriptions.add(TragoulSkeletalServant.onServant(TEST, new TragoulSkeletalServant.ServantListener() {
      @Override
      public void raised(PlayerRef owner, MobRef servant) {
        raised.add(servant);
      }

      @Override
      public void ended(UUID owner, MobRef servant) {
        ended.add(owner);
      }
    }));

    ServantTestRaise.ServantTestMob servant = ServantTestRaise.raise(pack, bench.player, spot(), 600);
    pack.surrender(servant);

    assertThat(raised).containsExactly(servant);
    assertThat(ended).containsExactly(bench.player.uuid());
  }

  @Test
  void aWeightlessServantFreesItsSlotAndAnExtraNeedsNone() {
    List<MobRef> pack = new ArrayList<>();
    for (int i = 0; i < 16; i++) {
      MobRef servant = this.pack.raise(bench.player, spot(), 1, 200);
      if (servant == null) {
        break;
      }
      pack.add(servant);
    }
    assertThat(pack).isNotEmpty();
    assertThat(this.pack.raise(bench.player, spot(), 1, 200)).isNull();

    MobRef extra = this.pack.raiseExtra(bench.player, spot(), 200);
    assertThat(extra).isNotNull();
    assertThat(this.pack.servants(bench.player.uuid())).contains(extra);
    assertThat(this.pack.raise(bench.player, spot(), 1, 200)).isNull();

    this.pack.slotWeight(pack.get(0), 0, 0);

    assertThat(this.pack.raise(bench.player, spot(), 1, 200)).isNotNull();
  }

  @Test
  void aBuffRaisesTheServantsHitsAndKeepsFireOffItForItsTime() {
    ServantTestRaise.ServantTestMob servant = ServantTestRaise.raise(pack, bench.player, spot(), 600);
    FakeLiving zombie = zombie(4.5D);

    EntityDamageEvent before = bench.adapt.post(fire(servant));
    pack.buff(servant, 0.5D, true, 100);
    EntityDamageByEntityEvent hit = bench.adapt.post(new EntityDamageByEntityEvent(zombie, servant, servant,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
    EntityDamageEvent burning = bench.adapt.post(fire(servant));

    assertThat(before.isCancelled()).isFalse();
    assertThat(hit.damage()).isCloseTo(6D, within(1.0E-9D));
    assertThat(burning.isCancelled()).isTrue();
  }

  @Test
  void anAddedGuardRoleBlocksHitsFromTheFront() {
    ServantTestRaise.ServantTestMob servant = bench.world.add(new ServantTestRaise.ServantTestMob(Id.minecraft("skeleton"),
        new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D, 0F, 0F)));
    servant.trait(EntityTrait.MONSTER);
    servant.setHealth(20D);
    servant.data().set(OWNER, bench.player.uuid().toString());
    pack.track(bench.player, servant, 0, ServantRole.BOWMAN, ServantLifetime.of(600, false, 72_000, 0D),
        System.currentTimeMillis());
    FakeLiving zombie = zombie(2.5D);

    double open = bench.adapt.post(struck(servant, zombie)).damage();
    pack.addRole(servant, ServantRole.GUARD);
    double guarded = bench.adapt.post(struck(servant, zombie)).damage();

    double blocked = ServantRoles.profile(ServantRole.GUARD, pack.getConfig()).frontBlockFraction();
    assertThat(open).isEqualTo(10D);
    assertThat(guarded).isCloseTo(10D * (1D - blocked), within(1.0E-9D));
    assertThat(blocked).isPositive();
  }

  @Test
  void aHoldPausesTheServantsCountdown() {
    ServantTestRaise.ServantTestMob servant = ServantTestRaise.raise(pack, bench.player, spot(), 600);
    long now = System.currentTimeMillis();
    long left = pack.expiresAt(servant) - now;

    ServantLifetime.hold(servant, Long.MAX_VALUE);
    assertThat(pack.expiresAt(servant)).isEqualTo(ServantPack.NEVER_EXPIRES);

    ServantLifetime.hold(servant, now + 60_000L);
    assertThat((double) pack.expiresAt(servant)).isCloseTo((double) (now + 60_000L + left), within(1_000D));
  }

  @Test
  void aHeldServantOutlivesItsTimerAndCrumblesOnceTheHoldEnds() {
    ServantTestRaise.ServantTestMob servant = ServantTestRaise.raise(pack, bench.player, spot(), 20);
    ServantLifetime.hold(servant, Long.MAX_VALUE);

    bench.advance(30);
    assertThat(pack.servants(bench.player.uuid())).containsExactly(servant);

    ServantLifetime.hold(servant, System.currentTimeMillis() - 5_000L);
    bench.advance(30);
    assertThat(pack.servants(bench.player.uuid())).isEmpty();
  }

  @Test
  void aSinkingServantGoesUnderThenRunsDone() {
    ServantTestRaise.ServantTestMob servant = ServantTestRaise.raise(pack, bench.player, spot(), 600);
    double standing = servant.location().y();
    List<Boolean> done = new ArrayList<>();

    assertThat(ServantRise.sink(pack, servant, 4, () -> done.add(true))).isTrue();
    bench.advance(2);
    assertThat(done).isEmpty();
    bench.advance(6);

    assertThat(done).containsExactly(true);
    assertThat(servant.location().y()).isCloseTo(standing - ServantRise.DEPTH, within(1.0E-9D));
    servant.setDead(true);
    assertThat(ServantRise.sink(pack, servant, 4, () -> done.add(true))).isFalse();
  }

  private Loc spot() {
    return new Loc(spawning, 0.5D, SignatureBench.Y, 0.5D);
  }

  private FakeLiving zombie(double z) {
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, z);
    zombie.setHealth(20D);
    return zombie;
  }

  private static EntityDamageEvent fire(MobRef servant) {
    return new EntityDamageEvent(servant, DamageCause.FIRE, Id.minecraft("in_fire"), 2D, FinalDamage.IDENTITY);
  }

  private static EntityDamageByEntityEvent struck(MobRef servant, FakeLiving attacker) {
    return new EntityDamageByEntityEvent(servant, attacker, attacker, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"),
        10D, false, FinalDamage.IDENTITY);
  }
}
