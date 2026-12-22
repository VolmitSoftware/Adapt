package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.blocking.BlockingCounterGuard;
import art.arcane.adapt.content.adaptation.blocking.BlockingPerfectGuard;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.BlockingTemperedGuard;
import art.arcane.adapt.content.adaptation.blocking.BlockingTemper;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemEquipRule;
import art.arcane.adapt.content.golem.GolemEquipmentSlot;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Optional;

/**
 * Golemancy leading Blocking, second ability: a shield handed to an iron or bone golem rides in its off hand. Hits
 * from its front arc are cut, and once every few seconds one frontal melee hit is a Perfect Guard that throws the
 * attacker back.
 */
public final class TowerShields extends PairAbility<TowerShields.Config> {
  private static final GolemEquipmentSlot HAND = GolemEquipmentSlot.OFF_HAND;
  private static final double BLOCKS_PER_SPEED = 2.2D;
  private static final double LIFT = 0.2D;
  private final Id key = Id.adapt("golemancy/tower_shields");
  private final Golems.Cooldowns perfects = new Golems.Cooldowns();

  public TowerShields(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
    GolemEquipRule.contribute(key, (GolemHandle golem, GolemEquipmentSlot place, ItemRef item) -> {
      PlayerRef owner = Golems.owner(golem);
      return place == HAND && BlockingShields.isShield(item) && owner != null && getActiveLevel(owner) > 0;
    });
  }

  @Override
  public void unregister() {
    GolemEquipRule.remove(key);
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().reductionByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().perfectEveryMillisByLevel, level) / 1000D, 1), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || (e.hand() != null && e.hand() != Hand.MAIN_HAND) || !player.isSneaking()
        || !(e.clicked() instanceof MobRef body) || getActiveLevel(player) <= 0) {
      return;
    }
    GolemHandle golem = Golems.of(body).orElse(null);
    if (golem == null || !player.uuid().equals(golem.owner()) || !carries(golem) || !UseDebounce.mayUse(e)) {
      return;
    }
    ItemRef held = player.inventory().mainHand();
    boolean give = BlockingShields.isShield(held);
    if (give == shielded(golem) || (!give && !held.isEmpty())) {
      return;
    }
    UseDebounce.bound(e);
    e.setCancelled(true);
    fire(player, body, body.location(), false, give ? new Give(golem, held) : new Take(golem));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Give give = context(Give.class);
    if (give != null) {
      ItemRef one = give.shield().copyWithAmount(1);
      if (!give.golem().equip(HAND, one)) {
        return Outcome.MISSED;
      }
      int left = give.shield().amount() - 1;
      player.inventory().setMainHand(left <= 0 ? give.shield().copyWithAmount(0) : give.shield().copyWithAmount(left));
      return Outcome.INSTANT;
    }
    Take take = context(Take.class);
    if (take != null) {
      Optional<ItemRef> back = take.golem().unequip(HAND, take.golem().state().equipment().get(HAND));
      if (back.isEmpty()) {
        return Outcome.MISSED;
      }
      for (ItemRef spill : player.inventory().addItem(back.get())) {
        player.world().dropItem(player.location().position(), spill);
      }
      return Outcome.INSTANT;
    }
    Guard guard = context(Guard.class);
    return guard == null ? Outcome.MISSED : block(player, use.level(), guard);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Golems.Hit hit = Golems.struck(e);
    if (hit == null || getActiveLevel(hit.owner()) <= 0 || !shielded(hit.golem()) || !faced(hit.body(), e.damager())) {
      return;
    }
    boolean melee = !(e.damager() instanceof ProjectileRef);
    boolean player = hit.other() instanceof PlayerRef;
    fire(hit.owner(), hit.other(), hit.body().location(), false, new Guard(hit.golem(), hit.other(), melee && !player, e));
  }

  private Outcome block(PlayerRef owner, int level, Guard guard) {
    EntityDamageByEntityEvent e = guard.hit();
    GolemHandle golem = guard.golem();
    MobRef body = golem.entity();
    boolean perfect = guard.perfectable() && !Mutations.farmed(owner, guard.attacker())
        && perfects.take(golem.id(), now(), perfectGap(owner, level));
    if (perfect) {
      e.setCancelled(true);
    } else {
      e.setDamage(e.damage() * (1D - byLevel(getConfig().reductionByLevel, level)));
    }
    wear(owner, golem);
    LivingRef attacker = guard.attacker();
    if (perfect && canHarm(owner, attacker)) {
      BlockingPerfectGuard.stagger(attacker, body.location(), getConfig().staggerTicks, getConfig().slowAmplifier,
          getConfig().knockbackBlocks / BLOCKS_PER_SPEED);
      attacker.setVelocity(attacker.velocity().withY(LIFT));
    }
    cue(body.location().add(0D, body.height() * 0.6D, 0D), new FxCue(GolemancyDeclarations.CUE_TOWER_SHIELD, FxArgs.builder()
            .vector("direction", attacker.location().position().subtract(body.location().position()))
            .flag("perfect", perfect).build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> {
          fx.burst(Particles.CRIT, perfect ? 10 : 4, 0.3D);
          if (perfect) {
            fx.chord(Sounds.ITEM_SHIELD_BLOCK, 1.0F, 1.0F, Sounds.BLOCK_ANVIL_LAND, 0.25F, 1.5F);
          } else {
            fx.sound(Sounds.ITEM_SHIELD_BLOCK, 0.9F, 1.0F);
          }
        });
    return Outcome.INSTANT;
  }

  /** Counter Guard shortens the gap between Perfect Guards, a share per level it holds, never past the cap. */
  private long perfectGap(PlayerRef owner, int level) {
    double shave = Math.min(getConfig().counterShaveCap,
        getConfig().counterShavePerLevel * Golems.level(BlockingCounterGuard.ID, owner));
    return (long) (byLevel(getConfig().perfectEveryMillisByLevel, level) * (1D - shave));
  }

  private boolean canHarm(PlayerRef owner, LivingRef attacker) {
    return attacker.isValid() && !attacker.isDead() && canDamageTarget(owner, attacker);
  }

  /** The shield loses a point per blocked hit and Tempered Guard puts some back; a shield worn through breaks. */
  private void wear(PlayerRef owner, GolemHandle golem) {
    String stored = golem.state().equipment().get(HAND);
    Optional<ItemRef> taken = stored == null ? Optional.empty() : golem.unequip(HAND, stored);
    if (taken.isEmpty()) {
      return;
    }
    ItemRef shield = taken.get();
    int tempered = Golems.level(BlockingTemperedGuard.ID, owner);
    int damage = shield.damage() + getConfig().wearPerHit;
    shield.setDamage(damage);
    if (tempered > 0) {
      BlockingTemper.repairShieldItem(this, shield, getConfig().repairPerHitPerLevel * tempered);
    }
    if (shield.maxDamage() > 0 && shield.damage() >= shield.maxDamage()) {
      Fx.now(this, golem.entity(), FxPriority.COMBAT, FxKind.AESTHETIC, owner).sound(Sounds.ITEM_SHIELD_BREAK, 0.8F, 1.0F);
      return;
    }
    golem.equip(HAND, shield);
  }

  /** Whether the hit comes from inside the golem's front arc. */
  private boolean faced(MobRef body, EntityRef source) {
    Vec3 facing = body.location().direction().withY(0D);
    Vec3 toward = source.location().position().subtract(body.location().position()).withY(0D);
    if (facing.lengthSquared() < 1.0E-6D || toward.lengthSquared() < 1.0E-6D) {
      return false;
    }
    double half = Math.toRadians(getConfig().arcDegrees / 2D);
    return facing.normalize().dot(toward.normalize()) >= Math.cos(half);
  }

  private static boolean carries(GolemHandle golem) {
    return golem.body() == GolemBody.IRON || golem.body() == GolemBody.BONE;
  }

  private static boolean shielded(GolemHandle golem) {
    return golem.state().equipment().containsKey(HAND);
  }

  private static long now() {
    return AdaptApi.clock().millis();
  }

  private record Give(GolemHandle golem, ItemRef shield) {
  }

  private record Take(GolemHandle golem) {
  }

  private record Guard(GolemHandle golem, LivingRef attacker, boolean perfectable, EntityDamageByEntityEvent hit) {
  }

  @ConfigDescription("A shield handed to an iron or bone golem cuts hits from its front and turns one aside every few seconds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a frontal hit's damage the shield takes away at levels 1, 2 and 3.", impact = "Higher values make a shielded golem harder to hurt from the front.")
    double[] reductionByLevel = {0.5D, 0.7D, 0.9D};
    @ConfigDoc(value = "Milliseconds between Perfect Guards of one golem at levels 1, 2 and 3.", impact = "Lower values throw attackers back more often.")
    long[] perfectEveryMillisByLevel = {3000L, 2500L, 2000L};
    @ConfigDoc(value = "Width in degrees of the golem's front that the shield covers.", impact = "Higher values cover more of the sides.")
    double arcDegrees = 120D;
    @ConfigDoc(value = "Blocks a Perfect Guard throws the attacker back.", impact = "Higher values push attackers farther.")
    double knockbackBlocks = 3D;
    @ConfigDoc(value = "Ticks the attacker is slowed after a Perfect Guard.", impact = "Higher values hold attackers back longer.")
    int staggerTicks = 40;
    @ConfigDoc(value = "Slowness amplifier after a Perfect Guard; 2 is Slowness III, about half speed.", impact = "Higher values slow attackers more.")
    int slowAmplifier = 2;
    @ConfigDoc(value = "Durability the shield loses for each hit it blocks.", impact = "Higher values wear shields out faster.")
    int wearPerHit = 1;
    @ConfigDoc(value = "Durability Tempered Guard restores per level it holds on every blocked hit.", impact = "Higher values keep shields lasting longer.")
    int repairPerHitPerLevel = 1;
    @ConfigDoc(value = "Share of the Perfect Guard gap each Counter Guard level takes off.", impact = "Higher values give Counter Guard more reach over the golem's shield.")
    double counterShavePerLevel = 0.1D;
    @ConfigDoc(value = "Most of the Perfect Guard gap Counter Guard can take off.", impact = "Higher values let Counter Guard shorten the gap further.")
    double counterShaveCap = 0.4D;
  }
}
