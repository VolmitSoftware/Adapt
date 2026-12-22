package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Subscription;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.world.LightningStrikeEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.AbilityHitLiving;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestPlatform;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** A {@link SignatureBench} for Seaborne and one partner, with the throws, jets and weather the abilities need. */
final class SeaBench {
  final SignatureBench bench;
  final String partner;

  SeaBench(Path data, Class<? extends SimpleSkill<?>> partnerSkill, String partner) {
    this(data, partnerSkill, partner, false);
  }

  /** A bench on {@code platform}, for tests that need fakes the default platform lacks, such as a viewer host. */
  SeaBench(TestPlatform platform, Class<? extends SimpleSkill<?>> partnerSkill, String partner) {
    bench = new SignatureBench(platform, List.of(SkillSeaborne.class, partnerSkill));
    this.partner = partner;
  }

  /** With {@code partnerFirst} the partner's handlers register, and so run at one priority, before Seaborne's. */
  SeaBench(Path data, Class<? extends SimpleSkill<?>> partnerSkill, String partner, boolean partnerFirst) {
    List<Class<? extends SimpleSkill<?>>> skills = new ArrayList<>();
    skills.add(SkillSeaborne.class);
    skills.add(partnerFirst ? 0 : 1, partnerSkill);
    bench = new SignatureBench(data, skills);
    this.partner = partner;
  }

  void close() {
    bench.close();
  }

  /** Mutates Seaborne leading the partner and learns {@code slot} at {@code level}, checking it is a {@code type}. */
  <S extends Signature<?>> S ability(AbilitySlot slot, int level, Class<S> type) {
    bench.ability("seaborne", partner, slot, level);
    return bench.handler("seaborne", partner, slot, type);
  }

  /** Mutates the pair without learning any ability. */
  void mutateOnly() {
    bench.kit.mutate("seaborne", partner);
  }

  /** Puts the bench player in water, swimming or not. */
  void inWater(boolean swimming) {
    bench.player.setInWater(true);
    bench.player.setSwimming(swimming);
  }

  /** Rain falls on the bench player. */
  /** The player drinks a potion they brewed carrying {@code effect}, which then runs on them. */
  void drinkOwn(EffectInstance effect) {
    FakeItem potion = FakeItem.of("potion");
    potion.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(effect)));
    Brews.stamp(potion, bench.player.uuid());
    bench.adapt.post(new PlayerItemConsumeEvent(bench.player, potion, Hand.MAIN_HAND, FakeItem.empty()));
    bench.player.addEffect(effect);
  }

  void rain() {
    bench.world.weather(true, false);
    bench.world.rainFalls(true);
  }

  /** A zombie {@code distance} blocks ahead of the player along +x. */
  FakeLiving zombie(double distance) {
    return MutationKit.zombie(bench.world, 0.5D + distance, SignatureBench.Y, 0.5D);
  }

  /** A zombie {@code distance} blocks ahead along +x that posts the damage a player deals it, as a server does. */
  AbilityHitLiving postingZombie(double distance, Adaptation<?> probe) {
    AbilityHitLiving zombie = new AbilityHitLiving(bench.adapt, probe, Id.minecraft("zombie"),
        new Loc(bench.world, 0.5D + distance, SignatureBench.Y, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.trait(EntityTrait.UNDEAD);
    return bench.world.add(zombie);
  }

  /** A hostile mob {@code distance} blocks ahead of the player along +x that can hold a target. */
  SeaMob monster(double distance) {
    SeaMob monster = new SeaMob(Id.minecraft("zombie"), new Loc(bench.world, 0.5D + distance, SignatureBench.Y, 0.5D));
    monster.trait(EntityTrait.MONSTER);
    monster.trait(EntityTrait.ENEMY);
    monster.trait(EntityTrait.UNDEAD);
    return bench.world.add(monster);
  }

  /** A trident the player has just thrown, launched through the bus so launch handlers tag it. */
  FakeProjectile throwTrident() {
    FakeProjectile trident = bench.world.add(new FakeProjectile(SeaborneKit.TRIDENT,
        new Loc(bench.world, 0.5D, SignatureBench.Y + 1.5D, 0.5D)));
    trident.setShooter(bench.player);
    trident.setItem(FakeItem.tool("trident", 250));
    trident.setVelocity(new Vec3(2D, 0D, 0D));
    bench.adapt.post(new ProjectileLaunchEvent(trident));
    return trident;
  }

  /** The thrown trident striking {@code target}: its damage event, then its hit event. */
  EntityDamageByEntityEvent tridentHit(FakeProjectile trident, FakeLiving target, double damage) {
    EntityDamageByEntityEvent hit = bench.adapt.post(new EntityDamageByEntityEvent(target, trident, bench.player,
        DamageCause.PROJECTILE, Id.minecraft("trident"), damage, false, FinalDamage.IDENTITY));
    bench.adapt.post(new ProjectileHitEvent(trident, target, null, null));
    return hit;
  }

  /** A sneak while swimming, facing +x, that leaves the player at jet speed along +x, as Hydro Jet's launch would. */
  PlayerToggleSneakEvent jet() {
    inWater(true);
    bench.player.teleport(bench.player.location().withRotation(-90F, 0F), TeleportCause.PLUGIN);
    bench.player.setVelocity(new Vec3(1.5D, 0D, 0D));
    return bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
  }

  /** A fishing bobber at {@code x, y, z} that has sat for {@code ticks} ticks. */
  FakeProjectile bobber(double x, double y, double z, int ticks) {
    FakeProjectile hook = bench.world.add(new FakeProjectile(Id.minecraft("fishing_bobber"), new Loc(bench.world, x, y, z)));
    hook.setShooter(bench.player);
    hook.setTicksLived(ticks);
    return hook;
  }

  /** The player reels in a caught {@code item} from a bobber at {@code x, y, z}. */
  PlayerFishEvent catchFish(String item, double x, double y, double z) {
    ItemEntityRef caught = bench.world.dropItem(new Vec3(x, y, z), FakeItem.of(item));
    return bench.adapt.post(new PlayerFishEvent(bench.player, caught, bobber(x, y, z, 200), PlayerFishEvent.State.CAUGHT_FISH, 1));
  }

  /** Items of {@code type} dropped in the world, the reeled catch included. */
  int dropped(String type) {
    return bench.world.items().stream().filter((FakeItemEntity item) -> item.isValid()
        && item.item().type().equals(Id.minecraft(type))).mapToInt((FakeItemEntity item) -> item.item().amount()).sum();
  }

  /** Lightning at {@code target}'s feet, as Storm Strike's bolt raises it in game. */
  LightningStrikeEvent lightning(EntityRef target) {
    FakeProjectile bolt = new FakeProjectile(Id.minecraft("lightning_bolt"), target.location());
    return bench.adapt.post(new LightningStrikeEvent(bench.world, bolt, target.location(), LightningStrikeEvent.Cause.CUSTOM));
  }

  /**
   * A melee hit of the player on {@code target} posted through every priority, with Storm Strike's bolt raising its
   * lightning inside the HIGHEST handler as it does in game.
   */
  EntityDamageByEntityEvent stormPunch(FakeLiving target, double damage) {
    Subscription bolt = bench.adapt.bus().register(this, EntityDamageByEntityEvent.class,
        EventPriority.HIGHEST, (EntityDamageByEntityEvent e) -> {
          if (e.entity() == target) {
            lightning(target);
          }
        });
    try {
      return BridgedPost.post(bench.adapt.bus(), () -> new EntityDamageByEntityEvent(target, bench.player,
          bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
    } finally {
      bolt.unregister();
    }
  }

  /** A melee hit of the player on {@code target}. */
  EntityDamageByEntityEvent punch(FakeLiving target, double damage) {
    return bench.kit.hit(bench.player, target, damage, false);
  }

  /** Whether {@code entity} is still in the world. */
  static boolean alive(EntityRef entity) {
    return entity.isValid() && !entity.isDead();
  }
}
