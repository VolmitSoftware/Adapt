package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakeLiving;

import java.util.List;

/** Shared steps for the Stealth ability tests. */
final class PairTests {
  private PairTests() {
  }

  /** A fresh mob two blocks east of the bench player. */
  static StealthPairMob mob(SignatureBench bench) {
    return StealthPairMob.at(bench.world, 2.5D, SignatureBench.Y, 0.5D);
  }

  /** The bench player kills {@code victim} with a melee hit. */
  static EntityDeathEvent kill(SignatureBench bench, LivingRef victim) {
    if (victim instanceof FakeLiving fake) {
      fake.setDead(true);
    }
    return bench.adapt.post(new EntityDeathEvent(victim, bench.player, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, List.of(), 0));
  }

  /** {@code mob} tries to target {@code target}; the posted event tells whether it was refused. */
  static EntityTargetEvent target(SignatureBench bench, StealthPairMob mob, LivingRef target) {
    return bench.adapt.post(new EntityTargetEvent(mob, target, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }

  /** A mob at {@code x} blocks east of the bench player tries to target the player. */
  static boolean refused(SignatureBench bench, double x) {
    StealthPairMob mob = StealthPairMob.at(bench.world, 0.5D + x, SignatureBench.Y, 0.5D);
    return target(bench, mob, bench.player).isCancelled();
  }

  /** A mob {@code x} blocks east of the bench player, facing it with a clear view. */
  static StealthPairMob watcher(SignatureBench bench, double x) {
    StealthPairMob mob = StealthPairMob.at(bench.world, 0.5D + x, SignatureBench.Y, 0.5D);
    mob.moveTo(mob.location().withRotation(90F, 0F));
    return mob;
  }

  /** Whether the bench player wears an invisibility veil. */
  static boolean veiled(SignatureBench bench) {
    return bench.player.hasEffect(Id.minecraft("invisibility"));
  }

  /** Moves the bench player by {@code dx} along x, posting the move. */
  static void move(SignatureBench bench, double dx) {
    Loc from = bench.player.location();
    Loc to = from.add(dx, 0, 0);
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
  }

  /**
   * Leaves a Phantom Decoy at level 1 for the bench player, marks its stand as the platform would, and posts the
   * sneak press the decoy abilities watch. Returns the decoy's stand.
   */
  static FakeLiving decoy(SignatureBench bench) {
    PhantomDecoy phantom = bench.upgrade("stealth", PhantomDecoy.class, 1);
    StealthShadowDecoy decoys = StealthShadowDecoy.of(bench.registry.getSkill("stealth"));
    FakeLiving stand = (FakeLiving) decoys.spawnDecoy(phantom, bench.player, phantom.getDecoyTicks(1), 12D,
        (PlayerRef owner) -> {
        });
    stand.trait(EntityTrait.ARMOR_STAND);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    return stand;
  }

  /** {@code attacker} strikes {@code target} in melee for {@code damage}. */
  static EntityDamageByEntityEvent strike(SignatureBench bench, LivingRef attacker, LivingRef target, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(target, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }

  /**
   * The bench player faces a wall three blocks ahead, holding {@code ammo}, and presses sneak: a Smoke Pellet cloud
   * lands just before the wall, close enough that the player stands in it.
   */
  static void throwPellet(SignatureBench bench, String ammo) {
    bench.world.set(0, SignatureBench.Y + 1, 3, "stone");
    bench.player.holding(bench.platform.host().items().create(Id.minecraft(ammo)).copyWithAmount(4));
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
  }

  /** Veils the bench player in invisibility, so every creature counts it unseen. */
  static void unseen(SignatureBench bench) {
    bench.player.addEffect(EffectInstance.of(Id.minecraft("invisibility"), 600, 0));
  }

  /** A dropped stack of {@code amount} {@code type} {@code x} blocks east of the bench player. */
  static FakeItemEntity drop(SignatureBench bench, String type, int amount, double x) {
    return bench.world.add(new FakeItemEntity(new Loc(bench.world, 0.5D + x, SignatureBench.Y, 0.5D),
        bench.platform.host().items().create(Id.minecraft(type)).copyWithAmount(amount)));
  }

  /** Learns Umbral Form at level 1 and wraps the bench player in its veil: sneaking, invisible, its layer started. */
  static UmbralForm meld(SignatureBench bench) {
    UmbralForm umbral = bench.upgrade("stealth", UmbralForm.class, 1);
    bench.player.setSneaking(true);
    unseen(bench);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    return umbral;
  }

  /** Puts a Ghost's Armor layer of {@code points} on the bench player, as Umbral Form builds it. */
  static void ghostArmor(SignatureBench bench, double points) {
    AdaptAttributeService.get().apply(bench.player, UmbralForm.ID.toString(), "armor", Attributes.ARMOR, points,
        AttributeOperation.ADD_VALUE);
  }

  /** The bench player kills a fresh mob. */
  static EntityDeathEvent kill(SignatureBench bench) {
    return kill(bench, mob(bench));
  }
}
