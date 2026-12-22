package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** {@link SignatureBench} with the steps the Axes ability tests share: learning parents and landing thrown axes. */
final class AxesBench {
  static final Id SNOWBALL = Id.minecraft("snowball");

  final SignatureBench bench;

  AxesBench(Path data, List<Class<? extends SimpleSkill<?>>> skills) {
    bench = new SignatureBench(data, skills);
  }

  void close() {
    bench.close();
  }

  /** Every cue and attachment of {@code cue} sent from now on, as it is sent. */
  List<AdaptEffectEvent> cues(Id cue) {
    List<AdaptEffectEvent> seen = new ArrayList<>();
    bench.adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (cue.equals(event.cue())) {
        seen.add(event);
      }
    });
    return seen;
  }

  /** Sets the player's level in the adaptation {@code id} of {@code skill}, as if learned. */
  <A extends Adaptation<?>> A learn(String skill, Id id, Class<A> type, int level) {
    A adaptation = type.cast(bench.registry.getAdaptation(id));
    bench.profile.getData().getSkillLine(skill).setAdaptation(adaptation, level);
    return adaptation;
  }

  /**
   * A thrown axe of {@code axe} flying from the player's eyes, as Throwing Axe spawns it. On a mutated Axes line only
   * Worldsplitter throws, so the player is given it first when they lack it.
   */
  ProjectileRef thrown(String axe) {
    if (bench.registry.getAdaptation(Worldsplitter.ID).getLevel(bench.player) <= 0) {
      bench.upgrade("axes", Worldsplitter.class, 1);
    }
    Loc eye = bench.player.eyeLocation();
    return (ProjectileRef) bench.world.spawn(SNOWBALL, eye, (EntityRef entity) -> {
      ProjectileRef ball = (ProjectileRef) entity;
      ball.setItem(FakeItem.tool(axe, 250));
      ball.setShooter(bench.player);
      ball.setVelocity(new Vec3(0D, 0D, 1D));
    });
  }

  /** Left-clicks the air so Worldsplitter throws the held axe; the axe in flight, or null when nothing was thrown. */
  ProjectileRef worldsplitterThrow() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, FakeItem.empty(),
        null, null, null, UseResult.DENY, UseResult.DEFAULT));
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof ProjectileRef ball && ball.isValid() && bench.player.uuid().equals(ball.shooterId())) {
        return ball;
      }
    }
    return null;
  }

  /** A thrown axe already in flight {@code ahead} blocks in front of the player, with its recovery stamp kept. */
  ProjectileRef stamped(double ahead) {
    ProjectileRef ball = thrown("iron_axe");
    ball.teleport(bench.player.location().add(0D, 1D, ahead), null);
    bench.player.data().set(DataKey.of(AxesKit.recoveryKey(ball.uuid()), DataCodecs.BYTE_ARRAY),
        AdaptApi.platform().host().items().serialize(FakeItem.tool("iron_axe", 250)));
    return ball;
  }

  /** Breaks a log of {@code type} at {@code x, y, z} with whatever the player holds. */
  void chop(int x, int y, int z, String type) {
    bench.world.set(x, y, z, type);
    bench.breakBlock(bench.world.blockAt(x, y, z));
    bench.world.set(x, y, z, "air");
  }

  /** Fells a six-log oak at {@code x, z} with a sneaking Timberfall swing and lets the tree come down. */
  void fell(int x, int z) {
    bench.player.setSneaking(true);
    for (int y = 61; y <= 66; y++) {
      bench.world.set(x, y, z, "oak_log");
    }
    bench.breakBlock(bench.world.blockAt(x, 61, z));
    bench.world.set(x, 61, z, "air");
    bench.advance(8);
  }

  /** Reports {@code victim} dead at the player's hand. */
  void kill(LivingRef victim) {
    bench.adapt.post(new EntityDeathEvent(victim, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        List.of(), 0));
  }

  /** Jumps, crouches in the air and lands with an axe held, as a Ground Smash is set off. */
  void smash() {
    smash(new Vec3(0D, 0D, 0D));
  }

  /** As {@link #smash()}, landing after moving {@code run} in the last tick. */
  void smash(Vec3 run) {
    bench.player.setOnGround(false);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    bench.player.setOnGround(true);
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at.add(run.multiply(-1D)), at));
  }

  /** Lands {@code ball} on {@code hit}. */
  ProjectileHitEvent land(ProjectileRef ball, EntityRef hit) {
    return bench.adapt.post(new ProjectileHitEvent(ball, hit, null, null));
  }

  /** Lands {@code ball} on the block {@code hit}. */
  ProjectileHitEvent land(ProjectileRef ball, BlockRef hit) {
    return bench.adapt.post(new ProjectileHitEvent(ball, null, hit, null));
  }
}
